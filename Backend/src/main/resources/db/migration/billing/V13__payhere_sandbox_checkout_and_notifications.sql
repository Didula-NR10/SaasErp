ALTER TABLE billing.payment_attempts ADD COLUMN provider_merchant_id varchar(32)
    CHECK (provider_merchant_id IS NULL OR
        (provider_code='PAYHERE' AND provider_merchant_id ~ '^[0-9]{1,32}$'));

CREATE TABLE billing.payhere_notification_receipts (
    id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
    attempt_id uuid NOT NULL REFERENCES billing.payment_attempts(id) ON DELETE RESTRICT,
    provider_environment varchar(16) NOT NULL CHECK(provider_environment='SANDBOX'),
    signed_digest char(64) NOT NULL CHECK(signed_digest ~ '^[0-9a-f]{64}$'),
    payment_reference_digest char(64) NOT NULL CHECK(payment_reference_digest ~ '^[0-9a-f]{64}$'),
    payload_digest char(64) NOT NULL CHECK(payload_digest ~ '^[0-9a-f]{64}$'),
    reported_amount numeric(12,2) NOT NULL CHECK(reported_amount>0),
    reported_currency char(3) NOT NULL CHECK(reported_currency='LKR'),
    provider_status varchar(2) NOT NULL CHECK(provider_status IN ('2','0','-1','-2','-3')),
    processing_state varchar(32) NOT NULL DEFAULT 'RECONCILIATION_REQUIRED'
        CHECK(processing_state='RECONCILIATION_REQUIRED'),
    outcome_code varchar(48) NOT NULL CHECK(outcome_code ~ '^[A-Z0-9_]{1,48}$'),
    received_at timestamptz NOT NULL DEFAULT pg_catalog.clock_timestamp(),
    UNIQUE(attempt_id,signed_digest,payment_reference_digest)
);
CREATE INDEX payhere_notification_payment_reference_idx
    ON billing.payhere_notification_receipts(provider_environment,payment_reference_digest);
REVOKE ALL ON billing.payhere_notification_receipts
    FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;

CREATE OR REPLACE FUNCTION billing.create_payhere_payment_attempt(
    p_session uuid,p_account uuid,p_company uuid,p_hostname text,p_order uuid,
    p_idempotency_digest text,p_canonical_request_digest text,p_environment text,
    p_provider_order_reference text,p_merchant_id text,p_correlation uuid)
RETURNS TABLE(
    attempt_id uuid,attempt_number integer,provider_order_reference text,
    amount numeric,currency text,attempt_state text,version bigint,
    created_at timestamptz,expires_at timestamptz,created_new boolean)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE
    v_order billing.orders%ROWTYPE;
    v_attempt billing.payment_attempts%ROWTYPE;
    v_idempotency billing.payment_attempt_idempotency%ROWTYPE;
    v_now timestamptz:=pg_catalog.clock_timestamp();
    v_attempt_id uuid:=pg_catalog.gen_random_uuid();
    v_attempt_number integer;
    v_expiry timestamptz;
    v_audit uuid;
BEGIN
    IF p_session IS NULL OR p_account IS NULL OR p_company IS NULL OR p_hostname IS NULL
       OR p_order IS NULL OR p_idempotency_digest IS NULL
       OR p_idempotency_digest !~ '^[0-9a-f]{64}$'
       OR p_canonical_request_digest IS NULL
       OR p_canonical_request_digest !~ '^[0-9a-f]{64}$'
       OR p_environment IS DISTINCT FROM 'SANDBOX'
       OR p_merchant_id IS NULL OR p_merchant_id !~ '^[0-9]{1,32}$'
       OR p_provider_order_reference IS NULL
       OR p_provider_order_reference !~ '^ph-[a-f0-9-]{36}$'
       OR p_correlation IS NULL
    THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid hosted payment attempt';
    END IF;
    IF NOT platform.authorize_company_session(
        p_session,p_account,p_company,p_hostname,'company.billing.purchase') THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Payment initiation denied';
    END IF;

    SELECT * INTO v_order FROM billing.orders
     WHERE id=p_order AND account_id=p_account AND company_id=p_company
     FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Billing order unavailable';
    END IF;

    SELECT * INTO v_idempotency FROM billing.payment_attempt_idempotency
     WHERE account_id=p_account AND company_id=p_company
       AND idempotency_digest=p_idempotency_digest
     FOR UPDATE;
    IF FOUND THEN
        IF v_idempotency.order_id<>p_order
           OR v_idempotency.canonical_request_digest<>p_canonical_request_digest THEN
            RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Payment idempotency key conflict';
        END IF;
        SELECT * INTO v_attempt FROM billing.payment_attempts
         WHERE id=v_idempotency.attempt_id AND order_id=p_order;
        IF NOT FOUND OR v_attempt.provider_code<>'PAYHERE'
           OR v_attempt.provider_environment<>p_environment
           OR v_attempt.provider_merchant_id IS DISTINCT FROM p_merchant_id THEN
            RAISE EXCEPTION USING ERRCODE='BL002',MESSAGE='Payment attempt unavailable';
        END IF;
        RETURN QUERY SELECT v_attempt.id,v_attempt.attempt_number,
            v_attempt.provider_order_reference,v_attempt.amount,v_attempt.currency::text,
            v_attempt.state,v_attempt.version,v_attempt.created_at,v_attempt.expires_at,false;
        RETURN;
    END IF;

    IF v_order.state<>'PENDING_PAYMENT' THEN
        RAISE EXCEPTION USING ERRCODE='P0001',MESSAGE='Billing order cannot accept payment';
    END IF;
    IF v_order.expires_at<=v_now THEN
        RAISE EXCEPTION USING ERRCODE='P0003',MESSAGE='Billing order is expired';
    END IF;
    IF EXISTS(
        SELECT 1 FROM billing.payment_attempts pa
        WHERE pa.order_id=p_order
          AND pa.state IN ('CREATED','CHECKOUT_PENDING','PENDING','UNKNOWN','REVIEW')) THEN
        RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Billing order has unresolved payment activity';
    END IF;

    SELECT COALESCE(max(pa.attempt_number),0)+1 INTO v_attempt_number
      FROM billing.payment_attempts pa WHERE pa.order_id=p_order;
    v_expiry:=LEAST(v_order.expires_at,v_now+INTERVAL '15 minutes');

    INSERT INTO billing.payment_attempts(
        id,order_id,attempt_number,provider_code,provider_environment,
        provider_order_reference,amount,currency,state,version,created_at,expires_at,provider_merchant_id)
    VALUES(v_attempt_id,p_order,v_attempt_number,'PAYHERE',p_environment,
        p_provider_order_reference,v_order.amount,v_order.currency,'PENDING',1,
        v_now,v_expiry,p_merchant_id);
    INSERT INTO billing.payment_attempt_idempotency(
        account_id,company_id,idempotency_digest,canonical_request_digest,order_id,attempt_id)
    VALUES(p_account,p_company,p_idempotency_digest,p_canonical_request_digest,p_order,v_attempt_id);

    v_audit:=platform.record_billing_audit(
        p_account,p_company,'BILLING_PAYMENT_ATTEMPT_CREATED','PAYMENT_ATTEMPT',
        v_attempt_id::text,'SUCCEEDED',p_correlation);
    INSERT INTO billing.financial_audit_details(
        security_audit_event_id,order_id,company_id,account_id,operation,
        previous_state,resulting_state,reason_code,request_digest,idempotency_digest)
    VALUES(v_audit,p_order,p_company,p_account,'CREATE_PAYMENT_ATTEMPT',
        NULL,'PENDING','PAYHERE_CHECKOUT_RESERVED',
        p_canonical_request_digest,p_idempotency_digest);

    RETURN QUERY SELECT v_attempt_id,v_attempt_number,p_provider_order_reference,
        v_order.amount,v_order.currency::text,'PENDING',1::bigint,v_now,v_expiry,true;
END;
$$;

REVOKE ALL ON FUNCTION billing.create_payhere_payment_attempt(
    uuid,uuid,uuid,text,uuid,text,text,text,text,text,uuid)
    FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
GRANT EXECUTE ON FUNCTION billing.create_payhere_payment_attempt(
    uuid,uuid,uuid,text,uuid,text,text,text,text,text,uuid)
    TO hich_runtime_dev,hich_runtime_test;

CREATE FUNCTION billing.receive_payhere_notification(
    p_environment text,p_merchant_id text,p_reference text,p_amount numeric,p_currency text,
    p_status text,p_signed_digest text,p_payment_digest text,p_payload_digest text,p_correlation uuid)
RETURNS TABLE(receipt_id uuid,duplicate boolean,conflict boolean,outcome_code text)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE
    v_attempt billing.payment_attempts%ROWTYPE;
    v_order billing.orders%ROWTYPE;
    v_id uuid:=pg_catalog.gen_random_uuid();
    v_duplicate uuid;
    v_conflict boolean:=false;
    v_reason text:='RETRIEVAL_REQUIRED';
    v_state text;
    v_audit uuid;
BEGIN
    IF p_environment IS DISTINCT FROM 'SANDBOX' OR p_merchant_id IS NULL
       OR p_merchant_id !~ '^[0-9]{1,32}$'
       OR p_reference IS NULL OR p_reference !~ '^[A-Za-z0-9._:-]{1,128}$'
       OR p_amount IS NULL OR p_amount<=0 OR p_amount>9999999999.99
       OR p_amount<>pg_catalog.round(p_amount,2) OR p_currency IS DISTINCT FROM 'LKR'
       OR p_status IS NULL OR p_status NOT IN ('2','0','-1','-2','-3')
       OR p_signed_digest IS NULL OR p_signed_digest !~ '^[0-9a-f]{64}$'
       OR p_payment_digest IS NULL OR p_payment_digest !~ '^[0-9a-f]{64}$'
       OR p_payload_digest IS NULL OR p_payload_digest !~ '^[0-9a-f]{64}$'
       OR p_correlation IS NULL THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid payment notification';
    END IF;
    -- The unsigned reference is a conflict/serialization hint, never payment authority.
    PERFORM pg_catalog.pg_advisory_xact_lock(
        pg_catalog.hashtextextended('PAYHERE|SANDBOX|'||p_payment_digest,0));
    SELECT * INTO v_attempt FROM billing.payment_attempts a
     WHERE a.provider_code='PAYHERE' AND a.provider_environment=p_environment
       AND a.provider_merchant_id=p_merchant_id AND a.provider_order_reference=p_reference;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Payment attempt unavailable';
    END IF;
    SELECT * INTO v_order FROM billing.orders o WHERE o.id=v_attempt.order_id FOR UPDATE;
    SELECT * INTO v_attempt FROM billing.payment_attempts a WHERE a.id=v_attempt.id FOR UPDATE;
    IF v_attempt.amount<>p_amount OR v_attempt.currency<>p_currency
       OR v_order.amount<>p_amount OR v_order.currency<>p_currency THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Payment notification terms mismatch';
    END IF;
    SELECT r.id INTO v_duplicate FROM billing.payhere_notification_receipts r
     WHERE r.attempt_id=v_attempt.id AND r.signed_digest=p_signed_digest
       AND r.payment_reference_digest=p_payment_digest;
    IF FOUND THEN
        RETURN QUERY SELECT v_duplicate,true,false,'ALREADY_RECORDED'::text;
        RETURN;
    END IF;
    v_state:=v_attempt.state;
    IF EXISTS(SELECT 1 FROM billing.payhere_notification_receipts r
        WHERE (r.attempt_id=v_attempt.id AND r.payment_reference_digest<>p_payment_digest)
           OR (r.provider_environment=p_environment AND r.payment_reference_digest=p_payment_digest
               AND r.attempt_id<>v_attempt.id)) THEN
        v_conflict:=true; v_reason:='UNSIGNED_PAYMENT_REFERENCE_CONFLICT';
    ELSIF EXISTS(SELECT 1 FROM billing.payhere_notification_receipts r
        WHERE r.attempt_id=v_attempt.id AND r.provider_status<>'0'
          AND p_status<>'0' AND r.provider_status<>p_status) THEN
        v_conflict:=true; v_reason:='SIGNED_STATUS_CONFLICT';
    ELSIF p_status='-3' THEN
        v_conflict:=true; v_reason:='CHARGEBACK_REQUIRES_RECONCILIATION';
    ELSIF v_order.state<>'PENDING_PAYMENT' OR v_order.expires_at<=pg_catalog.clock_timestamp() THEN
        v_conflict:=true; v_reason:='LATE_NOTIFICATION';
    END IF;
    IF v_state NOT IN ('SUCCEEDED','REVIEW') THEN
        IF v_conflict THEN v_state:='REVIEW';
        ELSIF v_state='UNKNOWN' THEN v_state:='UNKNOWN';
        ELSIF p_status='0' THEN v_state:='PENDING';
        ELSE v_state:='UNKNOWN'; END IF;
    END IF;
    INSERT INTO billing.payhere_notification_receipts(
        id,attempt_id,provider_environment,signed_digest,payment_reference_digest,payload_digest,
        reported_amount,reported_currency,provider_status,outcome_code)
    VALUES(v_id,v_attempt.id,p_environment,p_signed_digest,p_payment_digest,p_payload_digest,
        p_amount,p_currency,p_status,v_reason);
    IF v_state<>v_attempt.state THEN
        UPDATE billing.payment_attempts a SET state=v_state,version=a.version+1 WHERE a.id=v_attempt.id;
    END IF;
    v_audit:=platform.record_billing_audit(v_order.account_id,v_order.company_id,
        'BILLING_PAYMENT_RECONCILIATION_REQUIRED','PAYMENT_ATTEMPT',v_attempt.id::text,'FAILED',p_correlation);
    INSERT INTO billing.financial_audit_details(
        security_audit_event_id,order_id,company_id,account_id,operation,
        previous_state,resulting_state,reason_code,request_digest)
    VALUES(v_audit,v_order.id,v_order.company_id,v_order.account_id,'PAYMENT_EVENT_RECONCILE',
        v_attempt.state,v_state,v_reason,p_signed_digest);
    RETURN QUERY SELECT v_id,false,v_conflict,v_reason;
END;
$$;
REVOKE ALL ON FUNCTION billing.receive_payhere_notification(
    text,text,text,numeric,text,text,text,text,text,uuid)
    FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
GRANT EXECUTE ON FUNCTION billing.receive_payhere_notification(
    text,text,text,numeric,text,text,text,text,text,uuid)
    TO hich_runtime_dev,hich_runtime_test;
