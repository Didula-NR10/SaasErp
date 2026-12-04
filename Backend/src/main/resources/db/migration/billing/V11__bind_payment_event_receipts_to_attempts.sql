UPDATE billing.payment_event_receipts AS r
   SET attempt_id=a.id
  FROM billing.payment_attempts AS a
 WHERE r.attempt_id IS NULL
   AND a.provider_code=r.provider_code
   AND a.provider_environment=r.provider_environment
   AND a.provider_order_reference=r.provider_order_reference;

CREATE OR REPLACE FUNCTION billing.receive_simulated_payment_event(
    p_provider_environment text,p_event_id text,p_event_digest text,p_payload_digest text,
    p_key_id text,p_event_issued_at timestamptz,p_provider_order_reference text,
    p_provider_transaction_reference text,p_amount numeric,p_currency text,
    p_reported_state text)
RETURNS TABLE(receipt_id uuid,duplicate boolean,conflict boolean)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE
    v_id uuid:=pg_catalog.gen_random_uuid();
    v_attempt_id uuid;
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

    SELECT a.id INTO v_attempt_id
      FROM billing.payment_attempts a
     WHERE a.provider_code='INTERNAL_SIMULATOR'
       AND a.provider_environment=p_provider_environment
       AND a.provider_order_reference=p_provider_order_reference;

    INSERT INTO billing.payment_event_receipts(
        id,provider_code,provider_environment,event_id,event_digest,payload_digest,
        key_id,event_issued_at,provider_order_reference,provider_transaction_reference,
        reported_amount,reported_currency,reported_state,attempt_id)
    VALUES(v_id,'INTERNAL_SIMULATOR',p_provider_environment,p_event_id,p_event_digest,
        p_payload_digest,p_key_id,p_event_issued_at,p_provider_order_reference,
        p_provider_transaction_reference,p_amount,p_currency,p_reported_state,v_attempt_id)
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
           lease_owner=NULL,lease_until=NULL,processed_at=pg_catalog.clock_timestamp()
     WHERE id=v_existing.id;

    SELECT a.id,o.id,o.account_id,o.company_id
      INTO v_attempt_id,v_order_id,v_account_id,v_company_id
      FROM billing.payment_attempts a
      JOIN billing.orders o ON o.id=a.order_id
     WHERE a.provider_code=v_existing.provider_code
       AND a.provider_environment=v_existing.provider_environment
       AND a.provider_order_reference=v_existing.provider_order_reference
       AND (v_existing.attempt_id IS NULL OR a.id=v_existing.attempt_id);
    v_audit:=platform.record_billing_audit(
        v_account_id,v_company_id,'BILLING_PAYMENT_RECONCILIATION_REQUIRED',
        'PAYMENT_ATTEMPT',COALESCE(v_attempt_id::text,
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

REVOKE ALL ON FUNCTION billing.receive_simulated_payment_event(
    text,text,text,text,text,timestamptz,text,text,numeric,text,text)
    FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
GRANT EXECUTE ON FUNCTION billing.receive_simulated_payment_event(
    text,text,text,text,text,timestamptz,text,text,numeric,text,text)
    TO hich_runtime_dev,hich_runtime_test;
