-- Every resolved case retains an owned immutable basis; operator labels alone are not evidence.
ALTER TABLE billing.investigation_cases ADD CONSTRAINT billing_case_order_owner UNIQUE(id,order_id);
CREATE TABLE billing.case_resolution_evidence (
 case_id uuid PRIMARY KEY,order_id uuid NOT NULL,captured_transaction_id uuid,retrieval_evidence_id uuid,
 recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 FOREIGN KEY(case_id,order_id) REFERENCES billing.investigation_cases(id,order_id),
 FOREIGN KEY(captured_transaction_id,order_id) REFERENCES billing.payment_transactions(id,order_id),
 FOREIGN KEY(retrieval_evidence_id) REFERENCES billing.payhere_retrieval_evidence(id),
 CHECK((captured_transaction_id IS NOT NULL)<>(retrieval_evidence_id IS NOT NULL))
);
CREATE FUNCTION billing.bind_case_resolution_evidence() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_capture uuid;v_retrieval uuid;
BEGIN
 SELECT id INTO v_capture FROM billing.payment_transactions WHERE order_id=NEW.order_id
 AND provider_code='PAYHERE' AND provider_environment='SANDBOX' AND verification_method='PAYHERE_RETRIEVAL' ORDER BY verified_at,id LIMIT 1;
 IF v_capture IS NULL THEN
  SELECT e.id INTO v_retrieval FROM billing.payhere_retrieval_evidence e JOIN billing.payment_attempts a ON a.id=e.attempt_id
  WHERE a.order_id=NEW.order_id AND a.provider_code='PAYHERE' AND a.provider_environment='SANDBOX'
   AND a.provider_merchant_id=e.merchant_id ORDER BY e.received_at DESC,e.id LIMIT 1;
 END IF;
 IF v_capture IS NULL AND v_retrieval IS NULL THEN
  RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Independent case evidence required'; END IF;
 INSERT INTO billing.case_resolution_evidence(case_id,order_id,captured_transaction_id,retrieval_evidence_id)
 VALUES(NEW.id,NEW.order_id,v_capture,v_retrieval);
 RETURN NEW;
END;$$;
CREATE TRIGGER billing_case_resolution_basis BEFORE UPDATE OF state ON billing.investigation_cases
 FOR EACH ROW WHEN(NEW.state='RESOLVED' AND OLD.state='OPEN') EXECUTE FUNCTION billing.bind_case_resolution_evidence();
CREATE TRIGGER billing_case_resolution_evidence_immutable BEFORE UPDATE OR DELETE ON billing.case_resolution_evidence
 FOR EACH ROW EXECUTE FUNCTION billing.immutable_administration_evidence();
REVOKE ALL ON billing.case_resolution_evidence FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
REVOKE ALL ON FUNCTION billing.bind_case_resolution_evidence() FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
