-- Independent SANDBOX Merchant API evidence; callback payment IDs confer no authority.
ALTER TABLE billing.orders DROP CONSTRAINT orders_state_check;
ALTER TABLE billing.orders ADD CONSTRAINT orders_state_check CHECK(state IN (
 'PENDING_PAYMENT','CANCELLED','EXPIRED','SIMULATED_PAYMENT_VERIFIED','SIMULATED_PAYMENT_REVIEW',
 'PAYMENT_VERIFIED','PAYMENT_REVIEW'));

CREATE TABLE billing.payhere_reconciliation_jobs (
 attempt_id uuid PRIMARY KEY REFERENCES billing.payment_attempts(id) ON DELETE CASCADE,
 state varchar(16) NOT NULL DEFAULT 'READY' CHECK(state IN ('READY','PROCESSING','RETRY','DONE','REVIEW')),
 revision bigint NOT NULL DEFAULT 1 CHECK(revision>0),
 claim_count smallint NOT NULL DEFAULT 0 CHECK(claim_count BETWEEN 0 AND 5),
 next_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 lease_owner uuid, lease_token uuid, lease_until timestamptz,
 outcome varchar(48),
 CHECK((state='PROCESSING' AND lease_owner IS NOT NULL AND lease_token IS NOT NULL AND lease_until IS NOT NULL)
    OR(state<>'PROCESSING' AND lease_owner IS NULL AND lease_token IS NULL AND lease_until IS NULL))
);
CREATE TABLE billing.payhere_retrieval_evidence (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
 attempt_id uuid NOT NULL REFERENCES billing.payment_attempts(id),
 merchant_id varchar(32) NOT NULL CHECK(merchant_id ~ '^[0-9]{1,32}$'),
 environment varchar(16) NOT NULL CHECK(environment='SANDBOX'),
 outcome varchar(48) NOT NULL CHECK(outcome ~ '^[A-Z_]{1,48}$'),
 records jsonb NOT NULL CHECK(jsonb_typeof(records)='array' AND jsonb_array_length(records)<=50),
 evidence_digest char(64) NOT NULL CHECK(evidence_digest ~ '^[0-9a-f]{64}$'),
 received_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TRIGGER billing_payhere_retrieval_immutable BEFORE UPDATE OR DELETE ON billing.payhere_retrieval_evidence
 FOR EACH ROW EXECUTE FUNCTION billing.reject_payment_transaction_mutation();
ALTER TABLE billing.payment_transactions ALTER COLUMN event_receipt_id DROP NOT NULL;
ALTER TABLE billing.payment_transactions ADD COLUMN retrieval_evidence_id uuid REFERENCES billing.payhere_retrieval_evidence(id);
ALTER TABLE billing.payment_transactions DROP CONSTRAINT payment_transaction_provider_environment_check;
ALTER TABLE billing.payment_transactions DROP CONSTRAINT payment_transactions_verification_method_check;
ALTER TABLE billing.payment_transactions ADD CONSTRAINT payment_transaction_source_binding CHECK(
 (provider_code='INTERNAL_SIMULATOR' AND provider_environment IN ('TEST','DEVELOPMENT')
  AND verification_method='SIMULATOR_RETRIEVAL' AND event_receipt_id IS NOT NULL AND retrieval_evidence_id IS NULL)
 OR(provider_code='PAYHERE' AND provider_environment='SANDBOX' AND verification_method='PAYHERE_RETRIEVAL'
  AND event_receipt_id IS NULL AND retrieval_evidence_id IS NOT NULL));
CREATE TABLE billing.payhere_merchant_requests (
 merchant_id varchar(32) NOT NULL CHECK(merchant_id ~ '^[0-9]{1,32}$'),
 requested_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX payhere_merchant_requests_idx ON billing.payhere_merchant_requests(merchant_id,requested_at);
REVOKE ALL ON billing.payhere_reconciliation_jobs,billing.payhere_retrieval_evidence,billing.payhere_merchant_requests
 FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;

CREATE FUNCTION billing.acquire_payhere_merchant_request(p_merchant text) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_now timestamptz;
BEGIN
 IF p_merchant IS NULL OR p_merchant !~ '^[0-9]{1,32}$' THEN
  RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid Merchant API account'; END IF;
 PERFORM pg_advisory_xact_lock(hashtextextended('PAYHERE|SANDBOX|MERCHANT_API|'||p_merchant,0));
 v_now:=clock_timestamp();
 DELETE FROM billing.payhere_merchant_requests WHERE merchant_id=p_merchant AND requested_at<=v_now-interval '10 seconds';
 IF (SELECT count(*) FROM billing.payhere_merchant_requests WHERE merchant_id=p_merchant)>=20 THEN RETURN false; END IF;
 INSERT INTO billing.payhere_merchant_requests(merchant_id,requested_at) VALUES(p_merchant,v_now);
 RETURN true;
END;$$;

-- Callback writes only increment a durable generation; they do not confirm anything.
CREATE FUNCTION billing.queue_payhere_reconciliation() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 INSERT INTO billing.payhere_reconciliation_jobs(attempt_id) VALUES(NEW.attempt_id)
 ON CONFLICT(attempt_id) DO UPDATE SET revision=billing.payhere_reconciliation_jobs.revision+1,
  state=CASE WHEN billing.payhere_reconciliation_jobs.state='PROCESSING' THEN 'PROCESSING' ELSE 'READY' END,
  claim_count=CASE WHEN billing.payhere_reconciliation_jobs.state='PROCESSING' THEN billing.payhere_reconciliation_jobs.claim_count ELSE 0 END,
  next_at=clock_timestamp();
 RETURN NEW;
END;$$;
CREATE TRIGGER billing_payhere_queue AFTER INSERT ON billing.payhere_notification_receipts
 FOR EACH ROW EXECUTE FUNCTION billing.queue_payhere_reconciliation();

CREATE FUNCTION billing.claim_payhere_reconciliation(p_worker uuid,p_merchant text)
RETURNS TABLE(attempt_id uuid,lease_token uuid,revision bigint,order_reference text)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_job billing.payhere_reconciliation_jobs%ROWTYPE; v_now timestamptz:=clock_timestamp();
BEGIN
 IF p_worker IS NULL OR p_merchant IS NULL OR p_merchant !~ '^[0-9]{1,32}$' THEN
  RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid reconciliation claim'; END IF;
 INSERT INTO billing.payhere_reconciliation_jobs(attempt_id)
 SELECT a.id FROM billing.payment_attempts a WHERE a.provider_code='PAYHERE' AND a.provider_environment='SANDBOX'
  AND a.provider_merchant_id=p_merchant AND a.state IN ('PENDING','UNKNOWN','REVIEW')
 ON CONFLICT DO NOTHING;
 UPDATE billing.payhere_reconciliation_jobs j SET state='REVIEW',outcome='RETRY_EXHAUSTED',
  lease_owner=NULL,lease_token=NULL,lease_until=NULL
 WHERE j.claim_count>=5 AND (j.state='RETRY' OR(j.state='PROCESSING' AND j.lease_until<=v_now));
 SELECT j.* INTO v_job FROM billing.payhere_reconciliation_jobs j
 JOIN billing.payment_attempts a ON a.id=j.attempt_id
 WHERE a.provider_code='PAYHERE' AND a.provider_environment='SANDBOX' AND a.provider_merchant_id=p_merchant
 AND j.claim_count<5 AND ((j.state IN ('READY','RETRY') AND j.next_at<=v_now)
  OR(j.state='PROCESSING' AND j.lease_until<=v_now))
 ORDER BY j.next_at,j.attempt_id LIMIT 1 FOR UPDATE OF j SKIP LOCKED;
 IF NOT FOUND THEN RETURN; END IF;
 UPDATE billing.payhere_reconciliation_jobs j SET state='PROCESSING',claim_count=j.claim_count+1,
  lease_owner=p_worker,lease_token=gen_random_uuid(),lease_until=v_now+interval '45 seconds'
 WHERE j.attempt_id=v_job.attempt_id RETURNING j.* INTO v_job;
 RETURN QUERY SELECT v_job.attempt_id,v_job.lease_token,v_job.revision,a.provider_order_reference::text
  FROM billing.payment_attempts a WHERE a.id=v_job.attempt_id;
END;$$;

CREATE FUNCTION billing.complete_payhere_reconciliation(
 p_attempt uuid,p_worker uuid,p_token uuid,p_revision bigint,p_merchant text,p_environment text,
 p_outcome text,p_records jsonb,p_digest text,p_correlation uuid)
RETURNS text LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_job billing.payhere_reconciliation_jobs%ROWTYPE; v_attempt billing.payment_attempts%ROWTYPE;
 v_order billing.orders%ROWTYPE; v_tx billing.payment_transactions%ROWTYPE;
 v_item jsonb; v_id uuid:=gen_random_uuid(); v_audit uuid; v_reason text;
 v_now timestamptz:=clock_timestamp(); v_amount numeric; v_verified boolean:=false; v_result text;
BEGIN
 IF p_attempt IS NULL OR p_worker IS NULL OR p_token IS NULL OR p_revision IS NULL OR p_revision<1
 OR p_merchant IS NULL OR p_merchant !~ '^[0-9]{1,32}$' OR p_environment IS DISTINCT FROM 'SANDBOX'
 OR p_outcome IS NULL OR p_outcome NOT IN ('FOUND','PENDING','NOT_FOUND','AUTHENTICATION','RATE_LIMITED','UNAVAILABLE','MALFORMED')
 OR p_records IS NULL OR jsonb_typeof(p_records)<>'array' OR jsonb_array_length(p_records)>50
 OR(p_outcome<>'FOUND' AND jsonb_array_length(p_records)<>0)
 OR p_digest IS NULL OR p_digest !~ '^[0-9a-f]{64}$' OR p_correlation IS NULL THEN
 RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid retrieval evidence'; END IF;
 SELECT * INTO v_job FROM billing.payhere_reconciliation_jobs j WHERE j.attempt_id=p_attempt FOR UPDATE;
 IF NOT FOUND OR v_job.state<>'PROCESSING' OR v_job.lease_owner<>p_worker OR v_job.lease_token<>p_token
 OR v_job.lease_until<=v_now THEN
 RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Reconciliation claim is stale'; END IF;
 SELECT * INTO v_attempt FROM billing.payment_attempts a WHERE a.id=p_attempt;
 IF v_attempt.provider_code<>'PAYHERE' OR v_attempt.provider_environment<>p_environment
 OR v_attempt.provider_merchant_id IS DISTINCT FROM p_merchant THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Retrieval account mismatch'; END IF;
 -- Validate sanitized records again at the financial boundary, before preserving them.
 FOR v_item IN SELECT value FROM jsonb_array_elements(p_records) LOOP
  IF jsonb_typeof(v_item)<>'object' OR (SELECT count(*) FROM jsonb_object_keys(v_item))<>5
   OR(v_item->>'id') IS NULL OR(v_item->>'id') !~ '^[0-9]{1,32}$'
   OR(v_item->>'orderReference') IS NULL OR(v_item->>'orderReference') !~ '^[A-Za-z0-9._:-]{1,128}$'
   OR(v_item->>'currency') IS NULL OR(v_item->>'currency') !~ '^[A-Z]{3}$'
   OR(v_item->>'status') IS NULL OR(v_item->>'status') NOT IN ('RECEIVED','REFUND REQUESTED','REFUND PROCESSING','REFUNDED','CHARGEBACKED')
   OR jsonb_typeof(v_item->'amount') IS DISTINCT FROM 'number' THEN
   RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid retrieval record'; END IF;
  v_amount:=(v_item->>'amount')::numeric;
  IF v_amount<=0 OR v_amount>9999999999.99 OR round(v_amount,2)<>v_amount THEN
   RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid retrieval amount'; END IF;
 END LOOP;
 INSERT INTO billing.payhere_retrieval_evidence(id,attempt_id,merchant_id,environment,outcome,records,evidence_digest)
 VALUES(v_id,p_attempt,p_merchant,p_environment,p_outcome,p_records,p_digest);
 -- Recheck ownership and terms after HTTP. Order -> attempt lock order matches checkout.
 SELECT * INTO v_order FROM billing.orders o WHERE o.id=v_attempt.order_id FOR UPDATE;
 SELECT * INTO v_attempt FROM billing.payment_attempts a WHERE a.id=p_attempt FOR UPDATE;
 IF v_job.revision<>p_revision THEN v_reason:='NEW_NOTIFICATION';
 ELSIF p_outcome<>'FOUND' THEN v_reason:='RETRIEVAL_'||p_outcome;
 ELSIF jsonb_array_length(p_records)<>1 THEN v_reason:='MULTIPLE_OR_MISSING_PAYMENTS';
 ELSE
  v_item:=p_records->0; v_amount:=(v_item->>'amount')::numeric;
  IF (v_item->>'orderReference') IS DISTINCT FROM v_attempt.provider_order_reference THEN v_reason:='RETRIEVAL_IDENTITY_MISMATCH';
  ELSIF v_amount<>v_attempt.amount OR v_amount<>v_order.amount OR(v_item->>'currency')<>v_attempt.currency
   OR(v_item->>'currency')<>v_order.currency THEN v_reason:='RETRIEVAL_TERMS_MISMATCH';
  ELSIF(v_item->>'status')<>'RECEIVED' THEN v_reason:='REFUND_OR_CHARGEBACK';
  ELSE
   PERFORM pg_advisory_xact_lock(hashtextextended('PAYHERE|SANDBOX|TRANSACTION|'||(v_item->>'id'),0));
   SELECT * INTO v_tx FROM billing.payment_transactions t WHERE t.provider_code='PAYHERE'
    AND t.provider_environment='SANDBOX' AND t.provider_transaction_reference=v_item->>'id' FOR UPDATE;
   IF FOUND AND(v_tx.order_id<>v_order.id OR v_tx.attempt_id<>p_attempt OR v_tx.amount<>v_amount OR v_tx.currency<>v_item->>'currency') THEN
    v_reason:='TRANSACTION_REFERENCE_CONFLICT';
   ELSE
    IF NOT FOUND THEN
     INSERT INTO billing.payment_transactions(id,order_id,attempt_id,provider_code,provider_environment,
      provider_transaction_reference,amount,currency,provider_state,verification_method,retrieval_evidence_id)
     VALUES(gen_random_uuid(),v_order.id,p_attempt,'PAYHERE','SANDBOX',v_item->>'id',v_amount,v_item->>'currency',
      'SUCCEEDED','PAYHERE_RETRIEVAL',v_id);
    END IF;
    IF v_order.state='PAYMENT_VERIFIED' AND v_attempt.state='SUCCEEDED' THEN v_verified:=true;v_reason:='ALREADY_VERIFIED';
    ELSIF v_order.state='PENDING_PAYMENT' AND v_order.expires_at>v_now AND v_attempt.expires_at>v_now
     AND v_attempt.state IN ('PENDING','UNKNOWN') THEN
     UPDATE billing.orders SET state='PAYMENT_VERIFIED',version=version+1 WHERE id=v_order.id;
     UPDATE billing.payment_attempts SET state='SUCCEEDED',version=version+1 WHERE id=p_attempt;
     v_verified:=true;v_reason:='PAYMENT_VERIFIED';
    ELSE v_reason:='LATE_OR_REVIEW_PAYMENT'; END IF;
   END IF;
  END IF;
 END IF;
 IF NOT v_verified AND v_reason NOT IN ('NEW_NOTIFICATION','RETRIEVAL_PENDING','RETRIEVAL_NOT_FOUND',
  'RETRIEVAL_AUTHENTICATION','RETRIEVAL_RATE_LIMITED','RETRIEVAL_UNAVAILABLE','RETRIEVAL_MALFORMED') THEN
  IF v_attempt.state<>'SUCCEEDED' AND v_attempt.state<>'REVIEW' THEN
   UPDATE billing.payment_attempts SET state='REVIEW',version=version+1 WHERE id=p_attempt; END IF;
  IF v_order.state IN ('PENDING_PAYMENT','PAYMENT_VERIFIED') THEN
   UPDATE billing.orders SET state='PAYMENT_REVIEW',version=version+1 WHERE id=v_order.id; END IF;
 ELSIF NOT v_verified AND v_attempt.state='PENDING' THEN
  UPDATE billing.payment_attempts SET state='UNKNOWN',version=version+1 WHERE id=p_attempt;
 END IF;
 UPDATE billing.payhere_reconciliation_jobs SET state=CASE WHEN v_verified THEN 'DONE'
  WHEN v_reason IN ('NEW_NOTIFICATION','RETRIEVAL_PENDING','RETRIEVAL_NOT_FOUND','RETRIEVAL_AUTHENTICATION',
   'RETRIEVAL_RATE_LIMITED','RETRIEVAL_UNAVAILABLE','RETRIEVAL_MALFORMED') AND claim_count<5 THEN 'RETRY' ELSE 'REVIEW' END,
  next_at=v_now+(10*power(2,claim_count-1))*interval '1 second',outcome=v_reason,
  lease_owner=NULL,lease_token=NULL,lease_until=NULL WHERE attempt_id=p_attempt;
 SELECT state INTO v_result FROM billing.payment_attempts WHERE id=p_attempt;
 v_audit:=platform.record_billing_audit(v_order.account_id,v_order.company_id,
  CASE WHEN v_verified THEN 'BILLING_PAYMENT_EVENT_APPLIED' ELSE 'BILLING_PAYMENT_RECONCILIATION_REQUIRED' END,
  'PAYMENT_ATTEMPT',p_attempt::text,CASE WHEN v_verified THEN 'SUCCEEDED' ELSE 'FAILED' END,p_correlation);
 INSERT INTO billing.financial_audit_details(security_audit_event_id,order_id,company_id,account_id,operation,
  previous_state,resulting_state,reason_code,request_digest)
 VALUES(v_audit,v_order.id,v_order.company_id,v_order.account_id,
  CASE WHEN v_verified THEN 'APPLY_PAYMENT_EVENT' ELSE 'PAYMENT_EVENT_RECONCILE' END,
  v_attempt.state,v_result,v_reason,p_digest);
 RETURN v_reason;
END;$$;
REVOKE ALL ON FUNCTION billing.acquire_payhere_merchant_request(text),billing.queue_payhere_reconciliation(),
 billing.claim_payhere_reconciliation(uuid,text),
 billing.complete_payhere_reconciliation(uuid,uuid,uuid,bigint,text,text,text,jsonb,text,uuid)
 FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
GRANT EXECUTE ON FUNCTION billing.acquire_payhere_merchant_request(text),billing.claim_payhere_reconciliation(uuid,text),
 billing.complete_payhere_reconciliation(uuid,uuid,uuid,bigint,text,text,text,jsonb,text,uuid)
 TO hich_runtime_dev,hich_runtime_test;
