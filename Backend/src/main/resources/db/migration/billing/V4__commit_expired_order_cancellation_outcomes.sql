CREATE OR REPLACE FUNCTION billing.cancel_order(
    p_session uuid,p_account uuid,p_company uuid,p_hostname text,p_order uuid,
    p_expected_version bigint,p_idempotency_digest text,p_canonical_request_digest text,p_correlation uuid)
RETURNS bigint LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE
    v_order billing.orders%ROWTYPE;
    v_existing_request text;
    v_existing_order uuid;
    v_existing_version bigint;
    v_audit uuid;
BEGIN
    IF p_session IS NULL OR p_account IS NULL OR p_company IS NULL OR p_hostname IS NULL
       OR p_order IS NULL OR p_expected_version IS NULL OR p_expected_version<1
       OR p_idempotency_digest IS NULL OR p_canonical_request_digest IS NULL OR p_correlation IS NULL
       OR p_idempotency_digest !~ '^[0-9a-f]{64}$'
       OR p_canonical_request_digest !~ '^[0-9a-f]{64}$' THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid billing cancellation';
    END IF;
    IF NOT platform.authorize_company_session(p_session,p_account,p_company,p_hostname,'company.billing.cancel') THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Billing cancellation denied';
    END IF;

    SELECT i.order_id,i.canonical_request_digest
      INTO v_existing_order,v_existing_request
      FROM billing.order_idempotency i
     WHERE i.account_id=p_account AND i.company_id=p_company
       AND i.operation='CANCEL_ORDER' AND i.idempotency_digest=p_idempotency_digest
     FOR UPDATE;
    IF v_existing_order IS NOT NULL THEN
        IF v_existing_order<>p_order OR v_existing_request<>p_canonical_request_digest THEN
            RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Idempotency key reused for a different request';
        END IF;
        SELECT version INTO v_existing_version FROM billing.orders WHERE id=p_order;
        RETURN v_existing_version;
    END IF;

    SELECT * INTO v_order FROM billing.orders
     WHERE id=p_order AND account_id=p_account AND company_id=p_company
     FOR UPDATE;
    IF v_order.id IS NULL THEN
        RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Billing order unavailable';
    END IF;
    IF v_order.version<>p_expected_version THEN
        RAISE EXCEPTION USING ERRCODE='40001',MESSAGE='Billing order version changed';
    END IF;
    IF v_order.state='EXPIRED' THEN
        INSERT INTO billing.order_idempotency(
            account_id,company_id,operation,idempotency_digest,canonical_request_digest,order_id)
        VALUES(p_account,p_company,'CANCEL_ORDER',p_idempotency_digest,p_canonical_request_digest,p_order);
        RETURN v_order.version;
    END IF;
    IF v_order.expires_at<=clock_timestamp() THEN
        UPDATE billing.orders
           SET state='EXPIRED',version=version+1
         WHERE id=p_order AND version=p_expected_version
         RETURNING version INTO v_order.version;
        IF NOT FOUND THEN
            RAISE EXCEPTION USING ERRCODE='40001',MESSAGE='Billing order version changed';
        END IF;
        INSERT INTO billing.order_idempotency(
            account_id,company_id,operation,idempotency_digest,canonical_request_digest,order_id)
        VALUES(p_account,p_company,'CANCEL_ORDER',p_idempotency_digest,p_canonical_request_digest,p_order);
        v_audit := platform.record_security_audit(p_account,p_company,'BILLING_ORDER_EXPIRED','BILLING_ORDER',
            p_order::text,'EXPIRED',p_correlation);
        INSERT INTO billing.financial_audit_details(
            security_audit_event_id,order_id,company_id,account_id,operation,
            previous_state,resulting_state,reason_code,request_digest,idempotency_digest)
        VALUES(v_audit,p_order,p_company,p_account,'EXPIRE_ORDER','PENDING_PAYMENT','EXPIRED',
            'ORDER_DEADLINE',p_canonical_request_digest,p_idempotency_digest);
        RETURN v_order.version;
    END IF;
    IF v_order.state<>'PENDING_PAYMENT' THEN
        RAISE EXCEPTION USING ERRCODE='P0001',MESSAGE='Billing order cannot be cancelled';
    END IF;
    IF EXISTS (SELECT 1 FROM billing.payment_attempts WHERE order_id=p_order
               AND state NOT IN ('FAILED','CANCELLED','EXPIRED')) THEN
        RAISE EXCEPTION USING ERRCODE='P0001',MESSAGE='Billing order has unresolved payment activity';
    END IF;

    UPDATE billing.orders
       SET state='CANCELLED',cancelled_at=clock_timestamp(),version=version+1
     WHERE id=p_order AND version=p_expected_version;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE='40001',MESSAGE='Billing order version changed';
    END IF;
    INSERT INTO billing.order_idempotency(
        account_id,company_id,operation,idempotency_digest,canonical_request_digest,order_id)
    VALUES(p_account,p_company,'CANCEL_ORDER',p_idempotency_digest,p_canonical_request_digest,p_order);
    v_audit := platform.record_security_audit(p_account,p_company,'BILLING_ORDER_CANCELLED','BILLING_ORDER',
        p_order::text,'SUCCEEDED',p_correlation);
    INSERT INTO billing.financial_audit_details(
        security_audit_event_id,order_id,company_id,account_id,operation,
        previous_state,resulting_state,reason_code,request_digest,idempotency_digest)
    VALUES(v_audit,p_order,p_company,p_account,'CANCEL_ORDER','PENDING_PAYMENT','CANCELLED',
        'CUSTOMER_CANCELLED',p_canonical_request_digest,p_idempotency_digest);
    PERFORM platform.enqueue_stage06_notification(
        pg_catalog.gen_random_uuid(),'BILLING_ORDER_CANCELLED',p_account,p_company,
        'billing.order.cancelled',pg_catalog.jsonb_build_object('orderId',p_order,'companyId',p_company));
    RETURN p_expected_version+1;
END;
$$;

REVOKE ALL ON FUNCTION billing.cancel_order(
    uuid,uuid,uuid,text,uuid,bigint,text,text,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION billing.cancel_order(
    uuid,uuid,uuid,text,uuid,bigint,text,text,uuid) TO hich_runtime;
