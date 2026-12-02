ALTER TABLE billing.orders
    DROP CONSTRAINT orders_state_check;
ALTER TABLE billing.orders
    ALTER COLUMN state TYPE varchar(40);
ALTER TABLE billing.orders
    ADD CONSTRAINT orders_state_check CHECK (state IN (
        'PENDING_PAYMENT','CANCELLED','EXPIRED',
        'SIMULATED_PAYMENT_VERIFIED','SIMULATED_PAYMENT_REVIEW'));

ALTER TABLE billing.payment_attempts
    DROP CONSTRAINT payment_attempts_provider_code_check;
ALTER TABLE billing.payment_attempts
    DROP CONSTRAINT payment_attempts_provider_environment_check;
ALTER TABLE billing.payment_attempts
    DROP CONSTRAINT payment_attempts_state_check;
ALTER TABLE billing.payment_attempts
    ADD CONSTRAINT payment_attempts_provider_identity_check CHECK (
        (provider_code='INTERNAL_SIMULATOR' AND provider_environment IN ('TEST','DEVELOPMENT'))
        OR (provider_code='PAYHERE' AND provider_environment IN ('SANDBOX','LIVE')));
ALTER TABLE billing.payment_attempts
    ADD CONSTRAINT payment_attempts_state_check CHECK (state IN (
        'CREATED','CHECKOUT_PENDING','PENDING','UNKNOWN','SUCCEEDED',
        'FAILED','CANCELLED','EXPIRED','REVIEW'));
ALTER TABLE billing.payment_attempts
    ADD COLUMN expires_at timestamptz;
UPDATE billing.payment_attempts
   SET expires_at=created_at+INTERVAL '15 minutes'
 WHERE expires_at IS NULL;
ALTER TABLE billing.payment_attempts
    ALTER COLUMN expires_at SET NOT NULL;
ALTER TABLE billing.payment_attempts
    ADD CONSTRAINT payment_attempts_expiry_after_creation_check CHECK (expires_at>created_at);
ALTER TABLE billing.payment_attempts
    ADD COLUMN checkout_outcome varchar(32);
ALTER TABLE billing.payment_attempts
    ADD CONSTRAINT payment_attempts_checkout_outcome_check CHECK (
        checkout_outcome IS NULL OR checkout_outcome IN (
            'ACCEPTED','DEFINITIVE_FAILURE','UNAVAILABLE','UNCERTAIN'));
ALTER TABLE billing.payment_attempts
    ADD CONSTRAINT billing_payment_attempt_id_order_unique UNIQUE(id,order_id);

CREATE UNIQUE INDEX billing_one_unresolved_payment_attempt_per_order
    ON billing.payment_attempts(order_id)
    WHERE state IN ('CREATED','CHECKOUT_PENDING','PENDING','UNKNOWN','REVIEW');

CREATE TABLE billing.payment_attempt_idempotency (
    account_id uuid NOT NULL REFERENCES platform.accounts(id),
    company_id uuid NOT NULL REFERENCES platform.auth_companies(id),
    idempotency_digest char(64) NOT NULL
        CHECK (idempotency_digest ~ '^[0-9a-f]{64}$'),
    canonical_request_digest char(64) NOT NULL
        CHECK (canonical_request_digest ~ '^[0-9a-f]{64}$'),
    order_id uuid NOT NULL REFERENCES billing.orders(id),
    attempt_id uuid NOT NULL REFERENCES billing.payment_attempts(id),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY(account_id,company_id,idempotency_digest),
    FOREIGN KEY(attempt_id,order_id)
        REFERENCES billing.payment_attempts(id,order_id)
);

CREATE TABLE billing.payment_event_receipts (
    id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
    provider_code varchar(24) NOT NULL,
    provider_environment varchar(16) NOT NULL,
    event_id varchar(128) NOT NULL
        CHECK (event_id ~ '^[A-Za-z0-9._:-]{1,128}$'),
    event_digest char(64) NOT NULL CHECK (event_digest ~ '^[0-9a-f]{64}$'),
    conflicting_digest char(64) CHECK (
        conflicting_digest IS NULL OR conflicting_digest ~ '^[0-9a-f]{64}$'),
    conflict_count integer NOT NULL DEFAULT 0 CHECK (conflict_count>=0),
    payload_digest char(64) NOT NULL CHECK (payload_digest ~ '^[0-9a-f]{64}$'),
    key_id varchar(64) NOT NULL CHECK (key_id ~ '^[A-Za-z0-9._:-]{1,64}$'),
    event_issued_at timestamptz NOT NULL,
    provider_order_reference varchar(128) NOT NULL
        CHECK (provider_order_reference ~ '^[A-Za-z0-9._:-]{1,128}$'),
    provider_transaction_reference varchar(128)
        CHECK (provider_transaction_reference IS NULL OR
            provider_transaction_reference ~ '^[A-Za-z0-9._:-]{1,128}$'),
    reported_amount numeric(12,2) NOT NULL CHECK (reported_amount>0),
    reported_currency char(3) NOT NULL CHECK (reported_currency ~ '^[A-Z]{3}$'),
    reported_state varchar(16) NOT NULL
        CHECK (reported_state IN ('PENDING','SUCCEEDED','FAILED','CANCELLED')),
    retrieval_state varchar(16)
        CHECK (retrieval_state IS NULL OR retrieval_state IN (
            'PENDING','SUCCEEDED','FAILED','CANCELLED','NOT_FOUND','UNAVAILABLE')),
    retrieval_digest char(64)
        CHECK (retrieval_digest IS NULL OR retrieval_digest ~ '^[0-9a-f]{64}$'),
    attempt_id uuid REFERENCES billing.payment_attempts(id),
    processing_state varchar(32) NOT NULL DEFAULT 'RECEIVED'
        CHECK (processing_state IN ('RECEIVED','PROCESSING','APPLIED','RECONCILIATION_REQUIRED')),
    outcome_code varchar(48)
        CHECK (outcome_code IS NULL OR outcome_code ~ '^[A-Z0-9_]{1,48}$'),
    lease_owner uuid,
    lease_until timestamptz,
    claim_count smallint NOT NULL DEFAULT 0 CHECK (claim_count BETWEEN 0 AND 3),
    received_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    processed_at timestamptz,
    UNIQUE(provider_code,provider_environment,event_id),
    CONSTRAINT payment_event_provider_environment_check CHECK (
        provider_code='INTERNAL_SIMULATOR'
        AND provider_environment IN ('TEST','DEVELOPMENT')),
    CONSTRAINT payment_event_lease_binding_check CHECK (
        (processing_state='PROCESSING' AND lease_owner IS NOT NULL AND lease_until IS NOT NULL)
        OR (processing_state<>'PROCESSING' AND lease_owner IS NULL AND lease_until IS NULL))
);
CREATE INDEX billing_payment_event_processing_idx
    ON billing.payment_event_receipts(processing_state,received_at,id);

CREATE TABLE billing.payment_transactions (
    id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
    order_id uuid NOT NULL REFERENCES billing.orders(id) ON DELETE RESTRICT,
    attempt_id uuid NOT NULL,
    event_receipt_id uuid NOT NULL UNIQUE
        REFERENCES billing.payment_event_receipts(id) ON DELETE RESTRICT,
    provider_code varchar(24) NOT NULL,
    provider_environment varchar(16) NOT NULL,
    provider_transaction_reference varchar(128) NOT NULL
        CHECK (provider_transaction_reference ~ '^[A-Za-z0-9._:-]{1,128}$'),
    amount numeric(12,2) NOT NULL CHECK (amount>0),
    currency char(3) NOT NULL CHECK (currency='LKR'),
    provider_state varchar(16) NOT NULL CHECK (provider_state='SUCCEEDED'),
    verification_method varchar(32) NOT NULL
        CHECK (verification_method='SIMULATOR_RETRIEVAL'),
    verified_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE(provider_code,provider_environment,provider_transaction_reference),
    FOREIGN KEY(attempt_id,order_id)
        REFERENCES billing.payment_attempts(id,order_id) ON DELETE RESTRICT,
    CONSTRAINT payment_transaction_provider_environment_check CHECK (
        provider_code='INTERNAL_SIMULATOR'
        AND provider_environment IN ('TEST','DEVELOPMENT'))
);
CREATE INDEX billing_payment_transactions_order_idx
    ON billing.payment_transactions(order_id,verified_at,id);

ALTER TABLE billing.financial_audit_details
    DROP CONSTRAINT financial_audit_details_operation_check;
ALTER TABLE billing.financial_audit_details
    ALTER COLUMN previous_state TYPE varchar(40),
    ALTER COLUMN resulting_state TYPE varchar(40);
ALTER TABLE billing.financial_audit_details
    ADD CONSTRAINT financial_audit_details_operation_check CHECK (operation IN (
        'CREATE_ORDER','CANCEL_ORDER','EXPIRE_ORDER','CREATE_PAYMENT_ATTEMPT',
        'CHECKOUT_RESULT','APPLY_PAYMENT_EVENT','PAYMENT_EVENT_RECONCILE',
        'PAYMENT_EVENT_CONFLICT'));

CREATE FUNCTION billing.reject_payment_transaction_mutation()
RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
    RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Payment transaction evidence is immutable';
END;
$$;
CREATE TRIGGER billing_payment_transactions_immutable
    BEFORE UPDATE OR DELETE ON billing.payment_transactions
    FOR EACH ROW EXECUTE FUNCTION billing.reject_payment_transaction_mutation();

CREATE FUNCTION billing.create_simulated_payment_attempt(
    p_session uuid,p_account uuid,p_company uuid,p_hostname text,p_order uuid,
    p_idempotency_digest text,p_canonical_request_digest text,p_environment text,
    p_provider_order_reference text,p_correlation uuid)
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
       OR p_environment NOT IN ('TEST','DEVELOPMENT')
       OR p_provider_order_reference IS NULL
       OR p_provider_order_reference !~ '^sim-[a-f0-9-]{36}$'
       OR p_correlation IS NULL
    THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid simulated payment attempt';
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
        IF NOT FOUND THEN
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
        SELECT 1 FROM billing.payment_attempts
        WHERE order_id=p_order
          AND state IN ('CREATED','CHECKOUT_PENDING','PENDING','UNKNOWN','REVIEW')) THEN
        RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Billing order has unresolved payment activity';
    END IF;

    SELECT COALESCE(max(attempt_number),0)+1 INTO v_attempt_number
      FROM billing.payment_attempts WHERE order_id=p_order;
    v_expiry:=LEAST(v_order.expires_at,v_now+INTERVAL '15 minutes');

    INSERT INTO billing.payment_attempts(
        id,order_id,attempt_number,provider_code,provider_environment,
        provider_order_reference,amount,currency,state,version,created_at,expires_at)
    VALUES(v_attempt_id,p_order,v_attempt_number,'INTERNAL_SIMULATOR',p_environment,
        p_provider_order_reference,v_order.amount,v_order.currency,'CHECKOUT_PENDING',1,
        v_now,v_expiry);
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
        NULL,'CHECKOUT_PENDING','SIMULATED_CHECKOUT_RESERVED',
        p_canonical_request_digest,p_idempotency_digest);

    RETURN QUERY SELECT v_attempt_id,v_attempt_number,p_provider_order_reference,
        v_order.amount,v_order.currency::text,'CHECKOUT_PENDING',1::bigint,v_now,v_expiry,true;
END;
$$;

CREATE FUNCTION billing.get_payment_attempt(
    p_session uuid,p_account uuid,p_company uuid,p_hostname text,p_order uuid,
    p_attempt uuid,p_correlation uuid)
RETURNS TABLE(
    attempt_id uuid,order_id uuid,attempt_number integer,provider_code text,
    provider_environment text,provider_order_reference text,
    amount numeric,currency text,attempt_state text,
    version bigint,created_at timestamptz,expires_at timestamptz)
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    IF p_session IS NULL OR p_account IS NULL OR p_company IS NULL OR p_hostname IS NULL
       OR p_order IS NULL OR p_attempt IS NULL OR p_correlation IS NULL
       OR NOT platform.authorize_company_session(
           p_session,p_account,p_company,p_hostname,'company.billing.read') THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Payment attempt read denied';
    END IF;

    RETURN QUERY
    SELECT a.id,a.order_id,a.attempt_number,a.provider_code::text,
        a.provider_environment::text,a.provider_order_reference::text,
        a.amount,a.currency::text,a.state,
        a.version,a.created_at,a.expires_at
      FROM billing.payment_attempts a
      JOIN billing.orders o ON o.id=a.order_id
     WHERE a.id=p_attempt AND a.order_id=p_order
       AND o.account_id=p_account AND o.company_id=p_company;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Payment attempt unavailable';
    END IF;

    PERFORM platform.record_billing_audit(
        p_account,p_company,'BILLING_PAYMENT_STATUS_READ','BILLING_ORDER',
        p_order::text,'SUCCEEDED',p_correlation);
END;
$$;

CREATE FUNCTION billing.finish_simulated_checkout(
    p_attempt uuid,p_expected_version bigint,p_state text,p_outcome text,p_correlation uuid)
RETURNS bigint LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE
    v_order_id uuid;
    v_order billing.orders%ROWTYPE;
    v_attempt billing.payment_attempts%ROWTYPE;
    v_audit uuid;
BEGIN
    IF p_attempt IS NULL OR p_expected_version<1 OR p_correlation IS NULL
       OR p_state NOT IN ('PENDING','FAILED','UNKNOWN')
       OR p_outcome NOT IN ('ACCEPTED','DEFINITIVE_FAILURE','UNAVAILABLE','UNCERTAIN')
       OR NOT ((p_state='PENDING' AND p_outcome='ACCEPTED')
            OR (p_state='FAILED' AND p_outcome IN ('DEFINITIVE_FAILURE','UNAVAILABLE'))
            OR (p_state='UNKNOWN' AND p_outcome='UNCERTAIN')) THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid checkout outcome';
    END IF;

    SELECT order_id INTO v_order_id FROM billing.payment_attempts WHERE id=p_attempt;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Payment attempt unavailable';
    END IF;
    SELECT * INTO v_order FROM billing.orders WHERE id=v_order_id FOR UPDATE;
    SELECT * INTO v_attempt FROM billing.payment_attempts WHERE id=p_attempt FOR UPDATE;
    IF v_attempt.provider_code<>'INTERNAL_SIMULATOR' THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Simulator provider mismatch';
    END IF;
    IF v_attempt.state=p_state AND v_attempt.checkout_outcome=p_outcome THEN
        RETURN v_attempt.version;
    END IF;
    IF v_attempt.state<>'CHECKOUT_PENDING' OR v_attempt.version<>p_expected_version THEN
        RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Payment attempt state changed';
    END IF;

    UPDATE billing.payment_attempts
       SET state=p_state,checkout_outcome=p_outcome,version=version+1
     WHERE id=p_attempt AND version=p_expected_version;
    v_audit:=platform.record_billing_audit(
        v_order.account_id,v_order.company_id,'BILLING_PAYMENT_CHECKOUT_RECORDED',
        'PAYMENT_ATTEMPT',p_attempt::text,
        CASE WHEN p_state='PENDING' THEN 'SUCCEEDED' ELSE 'FAILED' END,p_correlation);
    INSERT INTO billing.financial_audit_details(
        security_audit_event_id,order_id,company_id,account_id,operation,
        previous_state,resulting_state,reason_code)
    VALUES(v_audit,v_order.id,v_order.company_id,v_order.account_id,'CHECKOUT_RESULT',
        'CHECKOUT_PENDING',p_state,p_outcome);
    RETURN p_expected_version+1;
END;
$$;

CREATE FUNCTION billing.receive_simulated_payment_event(
    p_provider_environment text,p_event_id text,p_event_digest text,p_payload_digest text,
    p_key_id text,p_event_issued_at timestamptz,p_provider_order_reference text,
    p_provider_transaction_reference text,p_amount numeric,p_currency text,
    p_reported_state text)
RETURNS TABLE(receipt_id uuid,duplicate boolean,conflict boolean)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE
    v_id uuid:=pg_catalog.gen_random_uuid();
    v_existing billing.payment_event_receipts%ROWTYPE;
    v_inserted integer;
    v_order_id uuid;
    v_account_id uuid;
    v_company_id uuid;
    v_audit uuid;
BEGIN
    IF p_provider_environment NOT IN ('TEST','DEVELOPMENT')
       OR p_event_id IS NULL OR p_event_id !~ '^[A-Za-z0-9._:-]{1,128}$'
       OR p_event_digest IS NULL OR p_event_digest !~ '^[0-9a-f]{64}$'
       OR p_payload_digest IS NULL OR p_payload_digest !~ '^[0-9a-f]{64}$'
       OR p_key_id IS NULL OR p_key_id !~ '^[A-Za-z0-9._:-]{1,64}$'
       OR p_event_issued_at IS NULL
       OR p_provider_order_reference IS NULL
       OR p_provider_order_reference !~ '^[A-Za-z0-9._:-]{1,128}$'
       OR (p_provider_transaction_reference IS NOT NULL
           AND p_provider_transaction_reference !~ '^[A-Za-z0-9._:-]{1,128}$')
       OR p_amount IS NULL OR p_amount<=0 OR p_amount<>pg_catalog.round(p_amount,2)
       OR p_currency IS DISTINCT FROM 'LKR'
       OR p_reported_state NOT IN ('PENDING','SUCCEEDED','FAILED','CANCELLED')
       OR (p_reported_state='SUCCEEDED' AND p_provider_transaction_reference IS NULL) THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid authenticated payment event';
    END IF;

    INSERT INTO billing.payment_event_receipts(
        id,provider_code,provider_environment,event_id,event_digest,payload_digest,
        key_id,event_issued_at,provider_order_reference,provider_transaction_reference,
        reported_amount,reported_currency,reported_state)
    VALUES(v_id,'INTERNAL_SIMULATOR',p_provider_environment,p_event_id,p_event_digest,
        p_payload_digest,p_key_id,p_event_issued_at,p_provider_order_reference,
        p_provider_transaction_reference,p_amount,p_currency,p_reported_state)
    ON CONFLICT(provider_code,provider_environment,event_id) DO NOTHING;
    GET DIAGNOSTICS v_inserted=ROW_COUNT;
    IF v_inserted=1 THEN
        RETURN QUERY SELECT v_id,false,false;
        RETURN;
    END IF;

    SELECT * INTO v_existing FROM billing.payment_event_receipts
     WHERE provider_code='INTERNAL_SIMULATOR'
       AND provider_environment=p_provider_environment AND event_id=p_event_id
     FOR UPDATE;
    IF v_existing.event_digest=p_event_digest THEN
        RETURN QUERY SELECT v_existing.id,true,false;
        RETURN;
    END IF;

    UPDATE billing.payment_event_receipts
       SET conflicting_digest=COALESCE(conflicting_digest,p_event_digest),
           conflict_count=CASE WHEN conflict_count<2147483647
                               THEN conflict_count+1 ELSE conflict_count END,
           processing_state='RECONCILIATION_REQUIRED',
           outcome_code='CONFLICTING_EVENT_ID',
           lease_owner=NULL,lease_until=NULL,processed_at=clock_timestamp()
     WHERE id=v_existing.id;

    SELECT o.id,o.account_id,o.company_id
      INTO v_order_id,v_account_id,v_company_id
      FROM billing.payment_attempts a
      JOIN billing.orders o ON o.id=a.order_id
     WHERE a.id=v_existing.attempt_id;
    v_audit:=platform.record_billing_audit(
        v_account_id,v_company_id,'BILLING_PAYMENT_RECONCILIATION_REQUIRED',
        'PAYMENT_ATTEMPT',COALESCE(v_existing.attempt_id::text,
            v_existing.provider_order_reference),'FAILED',pg_catalog.gen_random_uuid());
    IF v_order_id IS NOT NULL THEN
        INSERT INTO billing.financial_audit_details(
            security_audit_event_id,order_id,company_id,account_id,operation,
            previous_state,resulting_state,reason_code,request_digest)
        VALUES(v_audit,v_order_id,v_company_id,v_account_id,'PAYMENT_EVENT_CONFLICT',
            NULL,'RECONCILIATION_REQUIRED','CONFLICTING_EVENT_ID',p_event_digest);
    END IF;
    RETURN QUERY SELECT v_existing.id,false,true;
END;
$$;

CREATE FUNCTION billing.claim_simulated_payment_events(p_worker uuid,p_limit integer)
RETURNS TABLE(
    receipt_id uuid,event_id text,provider_environment text,provider_order_reference text,
    provider_transaction_reference text,reported_amount numeric,reported_currency text,
    reported_state text)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE
    v_now timestamptz:=pg_catalog.clock_timestamp();
BEGIN
    IF p_worker IS NULL OR p_limit IS NULL OR p_limit<1 OR p_limit>25 THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid payment event claim';
    END IF;
    UPDATE billing.payment_event_receipts
       SET processing_state='RECONCILIATION_REQUIRED',
           outcome_code='PROCESSING_RETRY_LIMIT',
           lease_owner=NULL,lease_until=NULL,processed_at=v_now
     WHERE processing_state='PROCESSING' AND lease_until<=v_now AND claim_count>=3;

    RETURN QUERY
    WITH candidates AS (
        SELECT r.id
          FROM billing.payment_event_receipts r
         WHERE r.processing_state='RECEIVED'
            OR (r.processing_state='PROCESSING' AND r.lease_until<=v_now
                AND r.claim_count<3)
         ORDER BY r.received_at,r.id
         FOR UPDATE SKIP LOCKED
         LIMIT p_limit
    )
    UPDATE billing.payment_event_receipts r
       SET processing_state='PROCESSING',lease_owner=p_worker,
           lease_until=v_now+INTERVAL '2 minutes',claim_count=claim_count+1
      FROM candidates c
     WHERE r.id=c.id
    RETURNING r.id,r.event_id,r.provider_environment,r.provider_order_reference,
        r.provider_transaction_reference,r.reported_amount,r.reported_currency::text,
        r.reported_state;
END;
$$;

CREATE FUNCTION billing.complete_simulated_payment_event(
    p_receipt uuid,p_worker uuid,p_retrieval_provider text,p_retrieval_environment text,
    p_retrieval_order_reference text,p_retrieval_transaction_reference text,
    p_retrieval_amount numeric,p_retrieval_currency text,p_retrieval_state text,
    p_retrieval_digest text)
RETURNS TABLE(processing_state text,outcome_code text,attempt_state text,transaction_id uuid)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE
    v_receipt billing.payment_event_receipts%ROWTYPE;
    v_attempt billing.payment_attempts%ROWTYPE;
    v_order billing.orders%ROWTYPE;
    v_order_id uuid;
    v_transaction billing.payment_transactions%ROWTYPE;
    v_audit uuid;
    v_reason text;
    v_next_attempt_state text;
    v_next_order_state text;
    v_tx_id uuid;
    v_now timestamptz:=pg_catalog.clock_timestamp();
BEGIN
    IF p_receipt IS NULL OR p_worker IS NULL
       OR p_retrieval_state NOT IN (
           'PENDING','SUCCEEDED','FAILED','CANCELLED','NOT_FOUND','UNAVAILABLE')
       OR p_retrieval_digest IS NULL OR p_retrieval_digest !~ '^[0-9a-f]{64}$'
       OR (p_retrieval_state IN ('PENDING','SUCCEEDED','FAILED','CANCELLED')
           AND (p_retrieval_provider IS NULL OR p_retrieval_environment IS NULL
             OR p_retrieval_order_reference IS NULL OR p_retrieval_amount IS NULL
             OR p_retrieval_currency IS NULL OR p_retrieval_amount<=0
             OR p_retrieval_amount<>pg_catalog.round(p_retrieval_amount,2)))
       OR (p_retrieval_state='SUCCEEDED' AND p_retrieval_transaction_reference IS NULL)
       OR (p_retrieval_transaction_reference IS NOT NULL
           AND p_retrieval_transaction_reference !~ '^[A-Za-z0-9._:-]{1,128}$') THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid independent payment retrieval';
    END IF;

    SELECT * INTO v_receipt FROM billing.payment_event_receipts
     WHERE id=p_receipt FOR UPDATE;
    IF NOT FOUND OR v_receipt.processing_state<>'PROCESSING'
       OR v_receipt.lease_owner<>p_worker OR v_receipt.lease_until<=v_now THEN
        RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Payment event claim is stale';
    END IF;

    SELECT a.order_id INTO v_order_id
      FROM billing.payment_attempts a
     WHERE a.provider_code=v_receipt.provider_code
       AND a.provider_environment=v_receipt.provider_environment
       AND a.provider_order_reference=v_receipt.provider_order_reference;
    IF NOT FOUND THEN
        UPDATE billing.payment_event_receipts
           SET processing_state='RECONCILIATION_REQUIRED',
               outcome_code='UNKNOWN_ATTEMPT_REFERENCE',retrieval_state=p_retrieval_state,
               retrieval_digest=p_retrieval_digest,lease_owner=NULL,lease_until=NULL,
               processed_at=v_now
         WHERE id=p_receipt;
        v_audit:=platform.record_billing_audit(
            NULL,NULL,'BILLING_PAYMENT_RECONCILIATION_REQUIRED','PAYMENT_ATTEMPT',
            v_receipt.provider_order_reference,'FAILED',pg_catalog.gen_random_uuid());
        RETURN QUERY SELECT 'RECONCILIATION_REQUIRED'::text,
            'UNKNOWN_ATTEMPT_REFERENCE'::text,NULL::text,NULL::uuid;
        RETURN;
    END IF;

    SELECT * INTO v_order FROM billing.orders WHERE id=v_order_id FOR UPDATE;
    SELECT * INTO v_attempt FROM billing.payment_attempts
     WHERE provider_order_reference=v_receipt.provider_order_reference
       AND provider_code=v_receipt.provider_code
       AND provider_environment=v_receipt.provider_environment
     FOR UPDATE;
    UPDATE billing.payment_event_receipts
       SET attempt_id=v_attempt.id,retrieval_state=p_retrieval_state,
           retrieval_digest=p_retrieval_digest
     WHERE id=p_receipt;

    IF p_retrieval_state='UNAVAILABLE' THEN
        v_reason:='RETRIEVAL_UNAVAILABLE';
    ELSIF p_retrieval_state='NOT_FOUND' THEN
        v_reason:='RETRIEVAL_NOT_FOUND';
    ELSIF p_retrieval_provider IS DISTINCT FROM v_receipt.provider_code
       OR p_retrieval_environment IS DISTINCT FROM v_receipt.provider_environment
       OR p_retrieval_order_reference IS DISTINCT FROM v_receipt.provider_order_reference THEN
        v_reason:='RETRIEVAL_IDENTITY_MISMATCH';
    ELSIF p_retrieval_amount IS DISTINCT FROM v_receipt.reported_amount
       OR p_retrieval_currency IS DISTINCT FROM v_receipt.reported_currency::text THEN
        v_reason:=CASE WHEN p_retrieval_amount IS DISTINCT FROM v_receipt.reported_amount
            THEN 'AMOUNT_MISMATCH' ELSE 'CURRENCY_MISMATCH' END;
    ELSIF v_receipt.reported_amount IS DISTINCT FROM v_attempt.amount
       OR v_receipt.reported_currency IS DISTINCT FROM v_attempt.currency THEN
        v_reason:='ORDER_AMOUNT_OR_CURRENCY_MISMATCH';
    ELSIF p_retrieval_state IS DISTINCT FROM v_receipt.reported_state
       OR p_retrieval_transaction_reference IS DISTINCT FROM
            v_receipt.provider_transaction_reference THEN
        v_reason:='PROVIDER_STATE_MISMATCH';
    END IF;

    IF v_reason IS NOT NULL THEN
        UPDATE billing.payment_event_receipts
           SET processing_state='RECONCILIATION_REQUIRED',outcome_code=v_reason,
               lease_owner=NULL,lease_until=NULL,processed_at=v_now
         WHERE id=p_receipt;
        IF v_attempt.state NOT IN ('SUCCEEDED','REVIEW') THEN
            UPDATE billing.payment_attempts
               SET state=CASE WHEN v_reason IN ('RETRIEVAL_UNAVAILABLE','RETRIEVAL_NOT_FOUND')
                              THEN 'UNKNOWN' ELSE 'REVIEW' END,
                   version=version+1
             WHERE id=v_attempt.id;
            v_next_attempt_state:=CASE
                WHEN v_reason IN ('RETRIEVAL_UNAVAILABLE','RETRIEVAL_NOT_FOUND')
                THEN 'UNKNOWN' ELSE 'REVIEW' END;
        ELSE
            v_next_attempt_state:=v_attempt.state;
        END IF;
        v_audit:=platform.record_billing_audit(
            v_order.account_id,v_order.company_id,
            'BILLING_PAYMENT_RECONCILIATION_REQUIRED','PAYMENT_ATTEMPT',
            v_attempt.id::text,'FAILED',pg_catalog.gen_random_uuid());
        INSERT INTO billing.financial_audit_details(
            security_audit_event_id,order_id,company_id,account_id,operation,
            previous_state,resulting_state,reason_code,request_digest)
        VALUES(v_audit,v_order.id,v_order.company_id,v_order.account_id,
            'PAYMENT_EVENT_RECONCILE',v_attempt.state,v_next_attempt_state,
            v_reason,v_receipt.event_digest);
        RETURN QUERY SELECT 'RECONCILIATION_REQUIRED'::text,v_reason,
            v_next_attempt_state,NULL::uuid;
        RETURN;
    END IF;

    IF v_receipt.reported_state='SUCCEEDED' THEN
        SELECT * INTO v_transaction FROM billing.payment_transactions
         WHERE provider_code=v_receipt.provider_code
           AND provider_environment=v_receipt.provider_environment
           AND provider_transaction_reference=v_receipt.provider_transaction_reference
         FOR UPDATE;
        IF FOUND THEN
            IF v_transaction.order_id=v_order.id
               AND v_transaction.attempt_id=v_attempt.id
               AND v_transaction.amount=v_receipt.reported_amount
               AND v_transaction.currency=v_receipt.reported_currency THEN
                UPDATE billing.payment_event_receipts
                   SET processing_state='APPLIED',outcome_code='DUPLICATE_TRANSACTION',
                       lease_owner=NULL,lease_until=NULL,processed_at=v_now
                 WHERE id=p_receipt;
                v_audit:=platform.record_billing_audit(
                    v_order.account_id,v_order.company_id,'BILLING_PAYMENT_EVENT_APPLIED',
                    'BILLING_ORDER',v_order.id::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
                INSERT INTO billing.financial_audit_details(
                    security_audit_event_id,order_id,company_id,account_id,operation,
                    previous_state,resulting_state,reason_code,request_digest)
                VALUES(v_audit,v_order.id,v_order.company_id,v_order.account_id,
                    'APPLY_PAYMENT_EVENT',v_order.state,v_order.state,
                    'DUPLICATE_TRANSACTION',v_receipt.event_digest);
                RETURN QUERY SELECT 'APPLIED'::text,'DUPLICATE_TRANSACTION'::text,
                    v_attempt.state,v_transaction.id;
                RETURN;
            END IF;
            v_reason:='TRANSACTION_REFERENCE_CONFLICT';
        ELSE
            v_tx_id:=pg_catalog.gen_random_uuid();
            INSERT INTO billing.payment_transactions(
                id,order_id,attempt_id,event_receipt_id,provider_code,
                provider_environment,provider_transaction_reference,amount,currency,
                provider_state,verification_method,verified_at)
            VALUES(v_tx_id,v_order.id,v_attempt.id,p_receipt,v_attempt.provider_code,
                v_attempt.provider_environment,v_receipt.provider_transaction_reference,
                v_receipt.reported_amount,v_receipt.reported_currency,'SUCCEEDED',
                'SIMULATOR_RETRIEVAL',v_now);
        END IF;

        v_next_order_state:=v_order.state;
        IF v_reason IS NULL AND v_order.state='PENDING_PAYMENT'
           AND v_order.expires_at>v_now
           AND v_attempt.state IN ('CHECKOUT_PENDING','PENDING','UNKNOWN') THEN
            UPDATE billing.payment_attempts
               SET state='SUCCEEDED',version=version+1
             WHERE id=v_attempt.id;
            UPDATE billing.orders
               SET state='SIMULATED_PAYMENT_VERIFIED',version=version+1
             WHERE id=v_order.id;
            v_next_attempt_state:='SUCCEEDED';
            v_next_order_state:='SIMULATED_PAYMENT_VERIFIED';
            v_reason:='SIMULATED_PAYMENT_VERIFIED';
        ELSE
            IF v_reason IS NULL THEN
                IF v_order.state='SIMULATED_PAYMENT_VERIFIED' THEN
                    v_reason:='DISTINCT_SECOND_SUCCESS';
                    UPDATE billing.orders
                       SET state='SIMULATED_PAYMENT_REVIEW',version=version+1
                     WHERE id=v_order.id;
                    v_next_order_state:='SIMULATED_PAYMENT_REVIEW';
                ELSIF v_order.state='PENDING_PAYMENT' AND v_order.expires_at<=v_now THEN
                    v_reason:='LATE_SUCCESS_AFTER_EXPIRY';
                    UPDATE billing.orders
                       SET state='EXPIRED',version=version+1
                     WHERE id=v_order.id;
                    v_next_order_state:='EXPIRED';
                ELSE
                    v_reason:='LATE_OR_CONTRADICTORY_SUCCESS';
                    v_next_order_state:=v_order.state;
                END IF;
            END IF;
            IF v_attempt.state<>'SUCCEEDED' THEN
                UPDATE billing.payment_attempts
                   SET state='REVIEW',version=version+1
                 WHERE id=v_attempt.id;
                v_next_attempt_state:='REVIEW';
            ELSE
                v_next_attempt_state:=v_attempt.state;
            END IF;
        END IF;

        IF v_reason='SIMULATED_PAYMENT_VERIFIED' THEN
            UPDATE billing.payment_event_receipts
               SET processing_state='APPLIED',outcome_code=v_reason,
                   lease_owner=NULL,lease_until=NULL,processed_at=v_now
             WHERE id=p_receipt;
            v_audit:=platform.record_billing_audit(
                v_order.account_id,v_order.company_id,'BILLING_PAYMENT_EVENT_APPLIED',
                'BILLING_ORDER',v_order.id::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
        ELSE
            UPDATE billing.payment_event_receipts
               SET processing_state='RECONCILIATION_REQUIRED',outcome_code=v_reason,
                   lease_owner=NULL,lease_until=NULL,processed_at=v_now
             WHERE id=p_receipt;
            v_audit:=platform.record_billing_audit(
                v_order.account_id,v_order.company_id,
                'BILLING_PAYMENT_RECONCILIATION_REQUIRED','PAYMENT_ATTEMPT',
                v_attempt.id::text,'FAILED',pg_catalog.gen_random_uuid());
        END IF;
        INSERT INTO billing.financial_audit_details(
            security_audit_event_id,order_id,company_id,account_id,operation,
            previous_state,resulting_state,reason_code,request_digest)
        VALUES(v_audit,v_order.id,v_order.company_id,v_order.account_id,
            CASE WHEN v_reason='SIMULATED_PAYMENT_VERIFIED'
                THEN 'APPLY_PAYMENT_EVENT' ELSE 'PAYMENT_EVENT_RECONCILE' END,
            v_order.state,v_next_order_state,v_reason,v_receipt.event_digest);
        RETURN QUERY SELECT
            CASE WHEN v_reason='SIMULATED_PAYMENT_VERIFIED'
                THEN 'APPLIED' ELSE 'RECONCILIATION_REQUIRED' END::text,
            v_reason,v_next_attempt_state,v_tx_id;
        RETURN;
    END IF;

    IF v_attempt.state IN ('SUCCEEDED','REVIEW') THEN
        v_reason:='OUT_OF_ORDER_PROVIDER_EVENT';
        UPDATE billing.payment_event_receipts
           SET processing_state='RECONCILIATION_REQUIRED',outcome_code=v_reason,
               lease_owner=NULL,lease_until=NULL,processed_at=v_now
         WHERE id=p_receipt;
        v_next_attempt_state:=v_attempt.state;
    ELSE
        UPDATE billing.payment_attempts
           SET state=v_receipt.reported_state,version=version+1
         WHERE id=v_attempt.id;
        UPDATE billing.payment_event_receipts
           SET processing_state='APPLIED',outcome_code=v_receipt.reported_state,
               lease_owner=NULL,lease_until=NULL,processed_at=v_now
         WHERE id=p_receipt;
        v_reason:=v_receipt.reported_state;
        v_next_attempt_state:=v_receipt.reported_state;
    END IF;
    v_audit:=platform.record_billing_audit(
        v_order.account_id,v_order.company_id,
        CASE WHEN v_reason='OUT_OF_ORDER_PROVIDER_EVENT'
            THEN 'BILLING_PAYMENT_RECONCILIATION_REQUIRED'
            ELSE 'BILLING_PAYMENT_EVENT_APPLIED' END,
        'PAYMENT_ATTEMPT',v_attempt.id::text,
        CASE WHEN v_reason='OUT_OF_ORDER_PROVIDER_EVENT' THEN 'FAILED' ELSE 'SUCCEEDED' END,
        pg_catalog.gen_random_uuid());
    INSERT INTO billing.financial_audit_details(
        security_audit_event_id,order_id,company_id,account_id,operation,
        previous_state,resulting_state,reason_code,request_digest)
    VALUES(v_audit,v_order.id,v_order.company_id,v_order.account_id,
        CASE WHEN v_reason='OUT_OF_ORDER_PROVIDER_EVENT'
            THEN 'PAYMENT_EVENT_RECONCILE' ELSE 'APPLY_PAYMENT_EVENT' END,
        v_attempt.state,v_next_attempt_state,v_reason,v_receipt.event_digest);
    RETURN QUERY SELECT
        CASE WHEN v_reason='OUT_OF_ORDER_PROVIDER_EVENT'
            THEN 'RECONCILIATION_REQUIRED' ELSE 'APPLIED' END::text,
        v_reason,v_next_attempt_state,NULL::uuid;
END;
$$;

REVOKE ALL ON TABLE billing.payment_attempt_idempotency,
    billing.payment_event_receipts,billing.payment_transactions
    FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
REVOKE ALL ON FUNCTION billing.create_simulated_payment_attempt(
    uuid,uuid,uuid,text,uuid,text,text,text,text,uuid),
    billing.get_payment_attempt(uuid,uuid,uuid,text,uuid,uuid,uuid),
    billing.finish_simulated_checkout(uuid,bigint,text,text,uuid),
    billing.receive_simulated_payment_event(
        text,text,text,text,text,timestamptz,text,text,numeric,text,text),
    billing.claim_simulated_payment_events(uuid,integer),
    billing.complete_simulated_payment_event(
        uuid,uuid,text,text,text,text,numeric,text,text,text)
    FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
GRANT EXECUTE ON FUNCTION billing.create_simulated_payment_attempt(
    uuid,uuid,uuid,text,uuid,text,text,text,text,uuid),
    billing.get_payment_attempt(uuid,uuid,uuid,text,uuid,uuid,uuid),
    billing.finish_simulated_checkout(uuid,bigint,text,text,uuid),
    billing.receive_simulated_payment_event(
        text,text,text,text,text,timestamptz,text,text,numeric,text,text),
    billing.claim_simulated_payment_events(uuid,integer),
    billing.complete_simulated_payment_event(
        uuid,uuid,text,text,text,text,numeric,text,text,text)
    TO hich_runtime_dev,hich_runtime_test;
