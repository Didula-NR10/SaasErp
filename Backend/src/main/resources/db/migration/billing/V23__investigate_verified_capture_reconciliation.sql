-- Explicit audited investigation may independently retrieve an already verified capture.
-- Reuse existing worker, merchant budget and evidence processor, never a second provider path.
CREATE FUNCTION billing.queue_investigated_captures() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 INSERT INTO billing.payhere_reconciliation_jobs(attempt_id)
 SELECT a.id FROM billing.payment_attempts a
 WHERE a.order_id=NEW.order_id AND a.state='SUCCEEDED' AND a.provider_code='PAYHERE' AND a.provider_environment='SANDBOX'
 AND EXISTS(SELECT 1 FROM billing.payment_transactions t WHERE t.attempt_id=a.id AND t.verification_method='PAYHERE_RETRIEVAL')
 ON CONFLICT(attempt_id) DO UPDATE SET state='READY',revision=billing.payhere_reconciliation_jobs.revision+1,
 claim_count=0,next_at=clock_timestamp(),lease_owner=NULL,lease_token=NULL,lease_until=NULL,outcome='ADMIN_CAPTURE_RECONCILE';
 RETURN NEW;
END;$$;
CREATE TRIGGER billing_investigated_capture_reconciliation AFTER INSERT ON billing.administration_evidence
 FOR EACH ROW WHEN(NEW.operation='RECONCILE') EXECUTE FUNCTION billing.queue_investigated_captures();
REVOKE ALL ON FUNCTION billing.queue_investigated_captures() FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
