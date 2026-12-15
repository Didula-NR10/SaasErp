-- Exact worker backend identity without granting broad statistics access to central logins.
CREATE OR REPLACE FUNCTION billing.claim_tenant_work(p_worker uuid)
RETURNS TABLE(event_id uuid,claim_token uuid)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE candidate record;token uuid;
BEGIN
 PERFORM platform.provisioning_identity('provisioner');
 IF NOT EXISTS(SELECT FROM platform.tenant_workers w 
 WHERE w.id=p_worker AND w.backend_pid=pg_backend_pid() AND tenant_admission.backend_matches(w.backend_pid,w.backend_start,session_user)) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Worker session is not registered';END IF;
 FOR candidate IN SELECT * FROM billing.pending_provisioning_events(25) LOOP
  IF NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_CLAIM|'||candidate.company_id,0)) THEN CONTINUE;END IF;
  IF EXISTS(SELECT FROM billing.provisioning_outbox oe JOIN billing.subscriptions os ON os.id=oe.subscription_id WHERE os.company_id=candidate.company_id AND oe.state='PROCESSING' AND oe.lease_until>clock_timestamp()) THEN CONTINUE;END IF;
  IF NOT pg_try_advisory_xact_lock(hashtextextended('PROVISIONING|'||candidate.event_id,0)) THEN CONTINUE;END IF;
  token:=billing.claim_provisioning_event(candidate.event_id);
  IF token IS NOT NULL THEN
   INSERT INTO platform.tenant_work_claims VALUES(candidate.event_id,token,p_worker);
   RETURN QUERY SELECT candidate.event_id,token;RETURN;
  END IF;
 END LOOP;
END;$$;
CREATE OR REPLACE FUNCTION billing.retry_tenant_work(p_event uuid,p_token uuid,p_worker uuid) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
BEGIN
 PERFORM platform.provisioning_identity('provisioner');
 IF NOT EXISTS(SELECT FROM platform.tenant_work_claims c JOIN platform.tenant_workers w ON w.id=c.worker
 
 WHERE c.event_id=p_event AND c.claim_token=p_token AND w.id=p_worker AND w.backend_pid=pg_backend_pid() AND tenant_admission.backend_matches(w.backend_pid,w.backend_start,session_user)) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Retry assignment rejected';END IF;
 RETURN billing.acknowledge_provisioning_readiness(p_event,p_token,false,gen_random_uuid());
END;$$;
