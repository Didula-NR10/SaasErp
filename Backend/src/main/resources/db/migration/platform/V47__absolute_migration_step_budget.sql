-- Start the non-renewable deadline before credential acquisition and job connection setup.
CREATE FUNCTION platform.start_tenant_migration_step(p_attempt uuid,p_remaining_ms integer) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE a platform.tenant_provisioning_attempts%ROWTYPE;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO a FROM platform.tenant_provisioning_attempts WHERE id=p_attempt FOR UPDATE NOWAIT;
 IF NOT FOUND OR a.state<>'CLAIMED' OR a.step_deadline IS NOT NULL OR p_remaining_ms NOT BETWEEN 1 AND 15000
 OR a.lease_until<clock_timestamp()+interval '20 seconds'
 OR NOT EXISTS(SELECT FROM billing.provisioning_outbox WHERE id=a.event_id AND state='PROCESSING' AND lease_token=a.claim_token AND lease_until=a.lease_until)
 OR NOT EXISTS(SELECT FROM platform.tenant_workers w WHERE w.id=a.worker AND tenant_admission.backend_matches(w.backend_pid,w.backend_start,('hich_provisioner_'||CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END)::name)) THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Migration step budget rejected';END IF;
 UPDATE platform.tenant_provisioning_attempts SET step_deadline=clock_timestamp()+p_remaining_ms*interval '1 millisecond' WHERE id=a.id;
END;$$;
REVOKE ALL ON FUNCTION platform.start_tenant_migration_step(uuid,integer) FROM PUBLIC,hich_runtime;
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN
 IF EXISTS(SELECT FROM pg_roles WHERE rolname='hich_issuer_'||suffix) THEN
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.start_tenant_migration_step(uuid,integer) TO %I','hich_issuer_'||suffix);
 END IF;
END;$$;
