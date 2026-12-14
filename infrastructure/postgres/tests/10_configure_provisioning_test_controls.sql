-- Isolated test controls only. This file is NEVER installed in hich_erp or production.
\set ON_ERROR_STOP on
BEGIN;
DO $$ BEGIN
 IF current_database()<>'hich_erp_test' OR current_user<>session_user OR session_user NOT IN ('hich_dev','postgres')
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user)
 OR to_regprocedure('provisioning_security.prepare_tenant_attempt(uuid,uuid)') IS NULL
 OR NOT EXISTS(SELECT FROM pg_roles WHERE rolname='hich_tenant_credential_test_control') THEN
 RAISE EXCEPTION 'Isolated provisioning fixture prerequisites rejected';END IF;
END;$$;
CREATE FUNCTION tenant_admission.test_configure_provisioner(p_verifier text) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
BEGIN
 IF current_database()<>'hich_erp_test' OR session_user<>'hich_tenant_credential_test_control'
 OR p_verifier IS NULL OR p_verifier !~ '^SCRAM-SHA-256\$4096:[A-Za-z0-9+/]{22}==\$[A-Za-z0-9+/]{43}=:[A-Za-z0-9+/]{43}=$'
 OR NOT EXISTS(SELECT FROM pg_authid WHERE rolname='hich_provisioner_test' AND NOT rolcanlogin AND rolpassword IS NULL
 AND NOT rolsuper AND NOT rolcreaterole AND NOT rolcreatedb AND NOT rolbypassrls AND NOT rolinherit AND rolconnlimit=2)
 OR EXISTS(SELECT FROM pg_auth_members WHERE member=(SELECT oid FROM pg_roles WHERE rolname='hich_provisioner_test')) THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='New isolated consumer configuration rejected';END IF;
 BEGIN EXECUTE format('ALTER ROLE hich_provisioner_test LOGIN PASSWORD %L',p_verifier);
 EXCEPTION WHEN OTHERS THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Isolated consumer verifier installation rejected';END;
END;$$;
CREATE FUNCTION tenant_admission.test_attest_provisioning_ingress(p_company uuid,p_digest text) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE host text;
BEGIN
 IF current_database()<>'hich_erp_test' OR session_user<>'hich_tenant_credential_test_control'
 OR p_company IS NULL OR p_company::text !~ '^0[456]a00000-' OR p_digest IS NULL OR p_digest !~ '^[0-9a-f]{64}$' THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Isolated ingress fixture rejected';END IF;
 SELECT c.hostname INTO STRICT host FROM platform.auth_companies c JOIN platform.company_profiles p ON p.company_id=c.id
 WHERE c.id=p_company AND p.business_name='Phase07 native fixture' AND c.hostname='phase07-'||p_company||'.example.test';
 INSERT INTO platform.tenant_ingress_attestations VALUES(p_company,host,p_digest,'hich_phase07_isolated_ingress_fixture',clock_timestamp()+interval '2 hours')
 ON CONFLICT(company_id) DO UPDATE SET hostname=excluded.hostname,evidence_digest=excluded.evidence_digest,verified_until=excluded.verified_until;
END;$$;
CREATE FUNCTION tenant_admission.test_cleanup_provisioning_company(p_company uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE schema_name text;owner_role text;r record;backend record;workers uuid[];
BEGIN
 IF current_database()<>'hich_erp_test' OR session_user<>'hich_tenant_credential_test_control'
 OR p_company IS NULL OR p_company::text !~ '^0[456]a00000-'
 OR NOT EXISTS(SELECT FROM platform.company_profiles WHERE company_id=p_company AND business_name='Phase07 native fixture') THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Isolated company cleanup scope rejected';END IF;
 schema_name:='tenant_'||replace(p_company::text,'-','');owner_role:='hich_t_o_'||replace(p_company::text,'-','');
 IF EXISTS(SELECT FROM platform.tenant_pool_generation WHERE company=p_company) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Close scoped runtime pools before cleanup';END IF;
 IF EXISTS(SELECT FROM pg_namespace WHERE nspname=schema_name AND pg_get_userbyid(nspowner)<>owner_role)
 OR EXISTS(SELECT FROM pg_namespace WHERE pg_get_userbyid(nspowner)=owner_role AND nspname<>schema_name) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unrecognized schema cleanup rejected';END IF;
 FOR r IN SELECT oid,rolname,rolsuper,rolcreaterole,rolcreatedb,rolbypassrls FROM pg_roles
 WHERE rolname ~ ('^hich_t_[orm]_'||replace(p_company::text,'-','')||'(_g[0-9]+)?$') LOOP
  IF r.rolsuper OR r.rolcreaterole OR r.rolcreatedb OR r.rolbypassrls
  OR EXISTS(SELECT FROM pg_database WHERE datdba=r.oid)
  OR EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE c.relowner=r.oid AND n.nspname<>schema_name)
  OR EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE p.proowner=r.oid AND n.nspname<>schema_name)
  OR EXISTS(SELECT FROM pg_type t JOIN pg_namespace n ON n.oid=t.typnamespace WHERE t.typowner=r.oid AND n.nspname<>schema_name) THEN
   RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unrecognized role cleanup rejected';END IF;
  EXECUTE format('ALTER ROLE %I NOLOGIN PASSWORD NULL',r.rolname);
  FOR backend IN SELECT pid,backend_start FROM pg_stat_activity WHERE usesysid=r.oid LOOP
   PERFORM pg_stat_clear_snapshot();
   IF EXISTS(SELECT FROM pg_stat_activity WHERE pid=backend.pid AND backend_start=backend.backend_start AND usesysid=r.oid) THEN PERFORM pg_terminate_backend(backend.pid,1000);END IF;
  END LOOP;
  PERFORM pg_stat_clear_snapshot();
  IF EXISTS(SELECT FROM pg_stat_activity WHERE usesysid=r.oid) THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Scoped role is not quiescent';END IF;
 END LOOP;
 IF to_regnamespace(schema_name) IS NOT NULL THEN EXECUTE format('DROP SCHEMA %I CASCADE',schema_name);END IF;
 FOR r IN SELECT rolname FROM pg_roles WHERE rolname ~ ('^hich_t_[orm]_'||replace(p_company::text,'-','')||'(_g[0-9]+)?$') ORDER BY rolname LOOP
  EXECUTE format('DROP OWNED BY %I',r.rolname);EXECUTE format('DROP ROLE %I',r.rolname);
 END LOOP;
 SELECT array_agg(DISTINCT worker) INTO workers FROM platform.tenant_provisioning_attempts WHERE company_id=p_company;
 ALTER TABLE billing.tenant_activation_receipts DISABLE TRIGGER tenant_receipt_immutable;
 DELETE FROM billing.tenant_activation_receipts WHERE company_id=p_company;
 ALTER TABLE billing.tenant_activation_receipts ENABLE TRIGGER tenant_receipt_immutable;
 DELETE FROM platform.tenant_operation_contexts WHERE company_id=p_company;
 DELETE FROM platform.tenant_ingress_attestations WHERE company_id=p_company;
 DELETE FROM platform.tenant_provisioning_audit WHERE company_id=p_company;
 DELETE FROM platform.tenant_work_claims WHERE event_id IN (SELECT event_id FROM platform.tenant_provisioning_attempts WHERE company_id=p_company);
 DELETE FROM platform.tenant_provisioning_attempts WHERE company_id=p_company;
 DELETE FROM platform.tenant_runtime_renewals WHERE company_id=p_company;
 DELETE FROM platform.tenant_runtime_credentials WHERE company=p_company;
 DELETE FROM provisioning_security.migration_credential_envelopes WHERE job_id IN (SELECT job_id FROM provisioning_security.credential_jobs WHERE company_id=p_company);
 DELETE FROM provisioning_security.credential_jobs WHERE company_id=p_company;
 DELETE FROM provisioning_security.authority_requests WHERE company_id=p_company;
 DELETE FROM platform.tenant_initialization_audit WHERE company_id=p_company;
 DELETE FROM platform.tenant_initialization_receipts WHERE company_id=p_company;
 DELETE FROM platform.tenant_product_resources WHERE company_id=p_company;
 DELETE FROM platform.tenant_host_reservations WHERE company_id=p_company;
 DELETE FROM platform.tenant_registry WHERE company_id=p_company;
 DELETE FROM platform.tenant_budget_instance b WHERE b.id=ANY(workers) AND NOT EXISTS(SELECT FROM platform.tenant_provisioning_attempts a WHERE a.worker=b.id)
 AND NOT EXISTS(SELECT FROM platform.tenant_workers w JOIN pg_stat_activity p ON p.pid=w.backend_pid AND p.backend_start=w.backend_start WHERE w.id=b.id);
END;$$;
REVOKE ALL ON FUNCTION tenant_admission.test_configure_provisioner(text),tenant_admission.test_attest_provisioning_ingress(uuid,text),tenant_admission.test_cleanup_provisioning_company(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION tenant_admission.test_configure_provisioner(text),tenant_admission.test_attest_provisioning_ingress(uuid,text),tenant_admission.test_cleanup_provisioning_company(uuid) TO hich_tenant_credential_test_control;
COMMIT;
