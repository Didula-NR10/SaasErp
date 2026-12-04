ALTER TABLE billing.payment_attempts
    ALTER COLUMN provider_order_reference TYPE text
        USING provider_order_reference::text,
    ALTER COLUMN state TYPE text
        USING state::text;
ALTER TABLE billing.payment_attempts
    ADD CONSTRAINT payment_attempts_provider_order_reference_length_check CHECK (
        provider_order_reference IS NULL OR pg_catalog.length(provider_order_reference)<=128);

CREATE OR REPLACE FUNCTION billing.claim_simulated_payment_events(p_worker uuid,p_limit integer)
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

    RETURN QUERY UPDATE billing.payment_event_receipts r
       SET processing_state='PROCESSING',lease_owner=p_worker,
           lease_until=v_now+INTERVAL '2 minutes',claim_count=r.claim_count+1
     WHERE r.id IN (
        SELECT candidate.id
          FROM billing.payment_event_receipts candidate
         WHERE candidate.processing_state='RECEIVED'
            OR (candidate.processing_state='PROCESSING'
                AND candidate.lease_until<=v_now AND candidate.claim_count<3)
         ORDER BY candidate.received_at,candidate.id
         LIMIT p_limit
         FOR UPDATE SKIP LOCKED)
    RETURNING r.id,r.event_id::text,r.provider_environment::text,
        r.provider_order_reference::text,r.provider_transaction_reference::text,
        r.reported_amount,r.reported_currency::text,r.reported_state::text;
END;
$$;
