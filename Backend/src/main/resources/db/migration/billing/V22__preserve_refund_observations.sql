-- Preserve sanitized conflicting/late provider evidence independently of the unique applied refund identity.
ALTER TABLE billing.refund_execution_attempts ADD COLUMN claim_token_digest char(64);
UPDATE billing.refund_execution_attempts SET claim_token_digest=encode(sha256(convert_to(lease_token::text,'UTF8')),'hex') WHERE lease_token IS NOT NULL;
CREATE FUNCTION billing.bind_refund_claim_token() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN NEW.claim_token_digest:=CASE WHEN NEW.lease_token IS NOT NULL THEN encode(sha256(convert_to(NEW.lease_token::text,'UTF8')),'hex') END;RETURN NEW;END;$$;
CREATE TRIGGER billing_refund_claim_token BEFORE INSERT ON billing.refund_execution_attempts FOR EACH ROW EXECUTE FUNCTION billing.bind_refund_claim_token();
REVOKE ALL ON FUNCTION billing.bind_refund_claim_token() FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
CREATE TABLE billing.refund_provider_observations (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),attempt_id uuid NOT NULL REFERENCES billing.refund_execution_attempts(id),
 reported_outcome text NOT NULL CHECK(reported_outcome IN ('SUCCEEDED','UNKNOWN','BLOCKED')),
 provider_refund_reference varchar(32) CHECK(provider_refund_reference ~ '^[0-9]{1,32}$'),
 received_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE UNIQUE INDEX billing_refund_observation_identity ON billing.refund_provider_observations(attempt_id,reported_outcome,COALESCE(provider_refund_reference,''));
CREATE TRIGGER billing_refund_observation_immutable BEFORE UPDATE OR DELETE ON billing.refund_provider_observations
 FOR EACH ROW EXECUTE FUNCTION billing.immutable_administration_evidence();
REVOKE ALL ON billing.refund_provider_observations FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
CREATE OR REPLACE FUNCTION billing.complete_admin_refund(p_attempt uuid,p_token uuid,p_outcome text,p_provider_reference text,p_correlation uuid)
RETURNS text LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE a billing.refund_execution_attempts%ROWTYPE;r billing.refund_requests%ROWTYPE;v_outcome text;
BEGIN
 SELECT r0.* INTO r FROM billing.refund_requests r0 JOIN billing.refund_execution_attempts a0 ON a0.refund_id=r0.id WHERE a0.id=p_attempt FOR UPDATE OF r0;
 SELECT * INTO a FROM billing.refund_execution_attempts WHERE id=p_attempt FOR UPDATE;
 IF a.id IS NULL OR p_token IS NULL OR a.claim_token_digest IS DISTINCT FROM encode(sha256(convert_to(p_token::text,'UTF8')),'hex') THEN RETURN 'STALE'; END IF;
 IF a.state<>'SUBMITTED' THEN
  IF a.state='UNKNOWN' THEN
   INSERT INTO billing.refund_provider_observations(attempt_id,reported_outcome,provider_refund_reference)
   VALUES(p_attempt,CASE WHEN p_outcome IN ('SUCCEEDED','UNKNOWN','BLOCKED') THEN p_outcome ELSE 'UNKNOWN' END,
    CASE WHEN p_provider_reference ~ '^[0-9]{1,32}$' THEN p_provider_reference END) ON CONFLICT DO NOTHING;
   PERFORM billing.record_administration_evidence(a.executor_session,a.executor_id,r.order_id,r.id,'LATE_REFUND_EVIDENCE','UNKNOWN','UNKNOWN','INDEPENDENT_REVIEW_REQUIRED',r.operation_digest,p_correlation);
  END IF;
  RETURN 'STALE';
 END IF;
 INSERT INTO billing.refund_provider_observations(attempt_id,reported_outcome,provider_refund_reference)
 VALUES(p_attempt,CASE WHEN p_outcome IN ('SUCCEEDED','UNKNOWN','BLOCKED') THEN p_outcome ELSE 'UNKNOWN' END,
 CASE WHEN p_provider_reference ~ '^[0-9]{1,32}$' THEN p_provider_reference END);
 -- Serialize identical provider references across different refund claims without discarding evidence.
 IF p_provider_reference ~ '^[0-9]{1,32}$' THEN PERFORM pg_advisory_xact_lock(hashtextextended('REFUND_REFERENCE|'||p_provider_reference,0)); END IF;
 v_outcome:=CASE WHEN p_outcome='SUCCEEDED' AND p_provider_reference ~ '^[0-9]{1,32}$' AND a.lease_until>clock_timestamp()
  AND NOT EXISTS(SELECT 1 FROM billing.refund_execution_attempts WHERE provider_refund_reference=p_provider_reference AND id<>p_attempt)
 THEN 'SUCCEEDED' ELSE 'UNKNOWN' END;
 UPDATE billing.refund_execution_attempts SET state=v_outcome,lease_token=NULL,lease_until=NULL,
 provider_refund_reference=CASE WHEN v_outcome='SUCCEEDED' THEN p_provider_reference END WHERE id=p_attempt;
 UPDATE billing.refund_requests SET state=v_outcome,version=version+1 WHERE id=r.id;
 UPDATE billing.orders SET state='PAYMENT_REVIEW',version=version+1 WHERE id=r.order_id AND state='PAYMENT_VERIFIED';
 PERFORM billing.record_administration_evidence(a.executor_session,a.executor_id,r.order_id,r.id,'REFUND_RESULT','SUBMITTED',v_outcome,
 'PROVIDER_RESULT',r.operation_digest,p_correlation);
 RETURN v_outcome;
END;$$;
