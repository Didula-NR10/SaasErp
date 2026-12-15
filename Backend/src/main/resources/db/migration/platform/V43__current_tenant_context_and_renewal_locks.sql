-- Current context lookup is API-only; the actual tenant transaction still binds and checks through commit.
CREATE FUNCTION platform.tenant_operation_context_current(p_token uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE c platform.tenant_operation_contexts%ROWTYPE;
 suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR session_user<>'hich_runtime_'||suffix THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant context reader rejected';END IF;
 SELECT * INTO c FROM platform.tenant_operation_contexts WHERE token=p_token AND expires_at>clock_timestamp();
 IF NOT FOUND THEN RETURN false;END IF;
 RETURN platform.authorize_tenant_session(c.session_id,c.account_id,c.company_id,c.hostname,c.permission_code)
 AND platform.tenant_erp_route(c.hostname,c.product_code)=c.company_id
 AND EXISTS(SELECT FROM platform.tenant_runtime_credentials WHERE company=c.company_id AND generation=c.generation AND state='ACTIVE' AND expires_at>clock_timestamp());
END;$$;
REVOKE ALL ON FUNCTION platform.tenant_operation_context_current(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.tenant_operation_context_current(uuid) TO hich_runtime;
-- Locking rows needs UPDATE authority. Keep that authority with their central owner,
-- rather than granting credential-capability owners raw writes to company/billing data.
CREATE FUNCTION platform.lock_runtime_renewal_authority(p_job uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE renewal platform.tenant_runtime_renewals%ROWTYPE;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO STRICT renewal FROM platform.tenant_runtime_renewals WHERE job_id=p_job;
 PERFORM FROM platform.auth_companies WHERE id=renewal.company_id AND status='ACTIVE' FOR SHARE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Renewal company unavailable';END IF;
 PERFORM FROM platform.catalog_products p JOIN platform.tenant_product_resources pr ON pr.product_code=p.code
 WHERE pr.company_id=renewal.company_id AND pr.state='READY' AND p.availability='AVAILABLE' AND p.provisioning_supported ORDER BY p.id FOR SHARE OF p NOWAIT;
 PERFORM FROM billing.subscription_periods WHERE company_id=renewal.company_id AND state='ALLOCATED' ORDER BY product_id,sequence FOR SHARE NOWAIT;
 PERFORM FROM platform.tenant_registry WHERE company_id=renewal.company_id AND state='BASE_READY' FOR SHARE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Renewal foundation unavailable';END IF;
 PERFORM FROM platform.tenant_product_resources WHERE company_id=renewal.company_id AND state='READY' ORDER BY product_code FOR SHARE NOWAIT;
 PERFORM FROM platform.tenant_runtime_renewals WHERE job_id=p_job AND state='PENDING' AND deadline>=clock_timestamp()+interval '20 seconds' FOR UPDATE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Renewal assignment expired';END IF;
END;$$;
REVOKE ALL ON FUNCTION platform.lock_runtime_renewal_authority(uuid) FROM PUBLIC,hich_runtime;
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN IF EXISTS(SELECT FROM pg_roles WHERE rolname='hich_security_owner_'||suffix) THEN
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.lock_runtime_renewal_authority(uuid) TO %I','hich_security_owner_'||suffix);
END IF;END;$$;

-- Read the actual backend identity through a fixed metadata-only authority.
CREATE OR REPLACE FUNCTION platform.attach_tenant_worker(p_worker uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE started timestamptz;
BEGIN
 PERFORM platform.provisioning_identity('provisioner');
 started:=tenant_admission.current_backend_start();
 IF EXISTS(SELECT FROM platform.tenant_workers WHERE id=p_worker AND backend_pid=pg_backend_pid() AND backend_start=started) THEN RETURN;END IF;
 PERFORM platform.register_tenant_budget(p_worker,0,2,1);
 INSERT INTO platform.tenant_workers VALUES(p_worker,pg_backend_pid(),started,clock_timestamp());
END;$$;

-- Read the actual backend identity through a fixed metadata-only authority.
CREATE OR REPLACE FUNCTION tenant_admission.bind_provisioning_step(p_attempt uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE a platform.tenant_provisioning_attempts%ROWTYPE;expected text;started timestamptz;
BEGIN
 SELECT * INTO a FROM platform.tenant_provisioning_attempts WHERE id=p_attempt FOR UPDATE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Migration assignment unavailable';END IF;
 expected:='hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't' END||'_m_'||replace(a.company_id::text,'-','')||'_g'||a.generation;
 IF expected IS NULL OR session_user<>expected OR a.state NOT IN ('CLAIMED','EXECUTING')
  OR a.lease_until<clock_timestamp()+interval '20 seconds'
  OR NOT EXISTS(SELECT FROM billing.provisioning_outbox e WHERE e.id=a.event_id AND e.lease_token=a.claim_token AND e.state='PROCESSING' AND e.lease_until=a.lease_until)
  OR NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||a.company_id,0)) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Migration assignment fence rejected';END IF;
 started:=tenant_admission.current_backend_start();
 IF a.migration_pid IS NOT NULL AND (a.migration_pid<>pg_backend_pid() OR a.migration_start IS DISTINCT FROM started) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Competing migration session rejected';END IF;
 UPDATE platform.tenant_provisioning_attempts SET state='EXECUTING',migration_pid=pg_backend_pid(),migration_start=started,
 step_deadline=least(clock_timestamp()+interval '15 seconds',lease_until) WHERE id=p_attempt;
 RETURN true;
END;$$;

-- Read the actual backend identity through a fixed metadata-only authority.
CREATE OR REPLACE FUNCTION tenant_admission.authorize_tenant_operation(p_token uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE c platform.tenant_operation_contexts%ROWTYPE;p uuid;expected text;started timestamptz;remaining_ms integer;
BEGIN
 SELECT * INTO STRICT c FROM platform.tenant_operation_contexts WHERE token=p_token;
 expected:='hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't' END||'_r_'||replace(c.company_id::text,'-','')||'_g'||c.generation;
 IF expected IS NULL OR session_user<>expected OR c.backend_pid IS NOT NULL OR c.expires_at<=clock_timestamp() THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant context binding rejected';END IF;
 -- Parent locks also fence enrollment/factor and membership changes through commit.
 PERFORM FROM platform.accounts WHERE id=c.account_id FOR SHARE NOWAIT;
 PERFORM FROM platform.auth_companies WHERE id=c.company_id FOR SHARE NOWAIT;
 PERFORM FROM platform.company_memberships WHERE account_id=c.account_id AND company_id=c.company_id FOR SHARE NOWAIT;
 PERFORM FROM platform.authorization_role_permissions rp JOIN platform.company_memberships m ON m.auth_role=rp.role_code
 WHERE m.account_id=c.account_id AND m.company_id=c.company_id AND rp.scope='COMPANY' AND rp.permission_code=c.permission_code FOR SHARE OF rp NOWAIT;
 SELECT id INTO STRICT p FROM platform.catalog_products WHERE code=c.product_code AND availability='AVAILABLE' AND provisioning_supported FOR SHARE NOWAIT;
 PERFORM FROM billing.subscription_periods WHERE id=c.period_id AND product_id=p AND company_id=c.company_id AND state='ALLOCATED'
 AND valid_from<=clock_timestamp() AND valid_until>clock_timestamp() FOR SHARE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant entitlement expired';END IF;
 PERFORM FROM platform.tenant_registry WHERE company_id=c.company_id AND state='BASE_READY' FOR SHARE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant foundation unavailable';END IF;
 PERFORM FROM platform.tenant_product_resources WHERE company_id=c.company_id AND product_code=c.product_code AND state='READY' FOR SHARE NOWAIT;
 IF NOT FOUND OR platform.tenant_erp_route(c.hostname,c.product_code) IS DISTINCT FROM c.company_id
 OR NOT platform.authorize_tenant_session(c.session_id,c.account_id,c.company_id,c.hostname,c.permission_code) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Current tenant transaction authority rejected';END IF;
 PERFORM FROM platform.tenant_runtime_credentials WHERE company=c.company_id AND generation=c.generation AND state='ACTIVE' AND expires_at>clock_timestamp() FOR SHARE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant credential generation rejected';END IF;
 started:=tenant_admission.current_backend_start();
 UPDATE platform.tenant_operation_contexts SET backend_pid=pg_backend_pid(),backend_start=started,transaction_id=pg_current_xact_id()
 WHERE token=p_token AND backend_pid IS NULL AND expires_at>clock_timestamp();
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant context already consumed';END IF;
 remaining_ms:=greatest(1,floor(extract(epoch FROM c.expires_at-clock_timestamp())*1000)::integer);
 PERFORM set_config('transaction_timeout',remaining_ms||'ms',true);
 PERFORM set_config('statement_timeout',remaining_ms||'ms',true);
 PERFORM set_config('idle_in_transaction_session_timeout',remaining_ms||'ms',true);
 RETURN true;
END;$$;

-- Read the actual backend identity through a fixed metadata-only authority.
CREATE OR REPLACE FUNCTION platform.guard_tenant_operation_commit() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE c platform.tenant_operation_contexts%ROWTYPE;started timestamptz;
BEGIN
 SELECT * INTO STRICT c FROM platform.tenant_operation_contexts WHERE token=NEW.token;
 started:=tenant_admission.current_backend_start();
 IF c.backend_pid IS DISTINCT FROM pg_backend_pid() OR c.backend_start IS DISTINCT FROM started
 OR c.transaction_id IS DISTINCT FROM pg_current_xact_id() OR c.expires_at<=clock_timestamp()
 OR NOT platform.authorize_tenant_session(c.session_id,c.account_id,c.company_id,c.hostname,c.permission_code)
 OR platform.tenant_erp_route(c.hostname,c.product_code) IS DISTINCT FROM c.company_id
 OR NOT EXISTS(SELECT FROM platform.tenant_runtime_credentials WHERE company=c.company_id AND generation=c.generation AND state='ACTIVE' AND expires_at>clock_timestamp()) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant authority expired before commit';END IF;
 RETURN NULL;
END;$$;
