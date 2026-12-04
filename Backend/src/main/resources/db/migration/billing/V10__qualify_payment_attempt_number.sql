CREATE OR REPLACE FUNCTION billing.create_simulated_payment_attempt(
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
