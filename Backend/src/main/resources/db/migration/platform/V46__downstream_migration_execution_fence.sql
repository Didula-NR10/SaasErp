-- Downstream enforcement uses actual session identity and a non-renewable server deadline.
CREATE OR REPLACE FUNCTION tenant_admission.bind_provisioning_step(p_attempt uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE a platform.tenant_provisioning_attempts%ROWTYPE;expected text;started timestamptz;
BEGIN
 SELECT * INTO a FROM platform.tenant_provisioning_attempts WHERE id=p_attempt FOR UPDATE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Migration assignment unavailable';END IF;
 expected:='hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't' END||'_m_'||replace(a.company_id::text,'-','')||'_g'||a.generation;
 IF expected IS NULL OR session_user<>expected OR a.state NOT IN ('CLAIMED','EXECUTING')
  OR a.lease_until<clock_timestamp()+interval '20 seconds' OR (a.step_deadline IS NOT NULL AND a.step_deadline<=clock_timestamp())
  OR NOT EXISTS(SELECT FROM billing.provisioning_outbox e WHERE e.id=a.event_id AND e.lease_token=a.claim_token AND e.state='PROCESSING' AND e.lease_until=a.lease_until)
  OR NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||a.company_id,0)) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Migration assignment fence rejected';END IF;
 started:=tenant_admission.current_backend_start();
 IF a.migration_pid IS NOT NULL AND (a.migration_pid<>pg_backend_pid() OR a.migration_start IS DISTINCT FROM started) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Competing migration session rejected';END IF;
 UPDATE platform.tenant_provisioning_attempts SET state='EXECUTING',migration_pid=pg_backend_pid(),migration_start=started,
 step_deadline=coalesce(step_deadline,least(clock_timestamp()+interval '15 seconds',lease_until)) WHERE id=p_attempt;
 RETURN true;
END;$$;


CREATE FUNCTION platform.enforce_tenant_migration_session() RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE company uuid; a platform.tenant_provisioning_attempts%ROWTYPE; remaining integer;
BEGIN
 IF session_user !~ '^hich_[dt]_m_[0-9a-f]{32}_g[0-9]+$' THEN RETURN; END IF;
 company:=substring(session_user from '^hich_[dt]_m_([0-9a-f]{32})_g')::uuid;
 -- Accepted pre-registry isolation fixtures retain their existing authority.
 IF NOT EXISTS(SELECT FROM platform.tenant_registry WHERE company_id=company) THEN RETURN;END IF;
 SELECT * INTO a FROM platform.tenant_provisioning_attempts
 WHERE company_id=company AND state='EXECUTING' AND migration_pid=pg_backend_pid()
 AND migration_start=tenant_admission.current_backend_start()
 AND session_user='hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't' END||'_m_'||replace(company::text,'-','')||'_g'||generation
 FOR SHARE NOWAIT;
 IF NOT FOUND OR a.step_deadline<=clock_timestamp() OR a.step_deadline IS NULL
 OR NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||company,0)) THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant migration execution fence rejected';END IF;
 PERFORM FROM billing.provisioning_outbox WHERE id=a.event_id AND state='PROCESSING' AND lease_token=a.claim_token
 AND lease_until=a.lease_until AND lease_until>clock_timestamp() FOR SHARE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant migration claim retired';END IF;
 remaining:=floor(extract(epoch FROM a.step_deadline-clock_timestamp())*1000);
 IF remaining<1 THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant migration deadline expired';END IF;
 PERFORM set_config('transaction_timeout',remaining::text,true);
 PERFORM set_config('statement_timeout',remaining::text,true);
 PERFORM set_config('idle_in_transaction_session_timeout',remaining::text,true);
END;$$;
REVOKE ALL ON FUNCTION platform.enforce_tenant_migration_session() FROM PUBLIC,hich_runtime;
CREATE FUNCTION platform.guard_tenant_migration_history() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
BEGIN
 PERFORM platform.enforce_tenant_migration_session();
 IF TG_OP<>'INSERT' OR NOT NEW.success OR NEW.installed_by<>('hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' ELSE 't' END||'_o_'||substring(session_user from '^hich_[dt]_m_([0-9a-f]{32})_g'))
 OR NOT ((NEW.version='0' AND NEW.type='BASELINE' AND NEW.description='Verified tenant foundation' AND NEW.checksum IS NULL)
 OR (NEW.version='1' AND NEW.type='SQL' AND NEW.script='V1__tenant_resource_manifest.sql' AND NEW.checksum=-881314649)
 OR (NEW.version='2' AND NEW.type='SQL' AND NEW.script='V2__tenant_activation_contract.sql' AND NEW.checksum=114347527)) THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant migration history mutation rejected';END IF;
 RETURN NEW;
END;$$;
REVOKE ALL ON FUNCTION platform.guard_tenant_migration_history() FROM PUBLIC,hich_runtime;
