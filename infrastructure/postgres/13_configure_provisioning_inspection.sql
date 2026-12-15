-- Additive strict native schema inspection and retired-claim recovery; preserves installed source files.
\set ON_ERROR_STOP on
BEGIN;
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR current_user<>session_user OR session_user NOT IN ('hich_dev','postgres')
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user)
 OR current_setting('server_version_num')::int NOT BETWEEN 170000 AND 179999
 OR to_regprocedure('platform.tenant_claim_quarantined(uuid,uuid)') IS NULL
 OR to_regprocedure('tenant_admission.current_backend_start()') IS NULL
 OR to_regprocedure('provisioning_security.inspect_owned_tenant_schema(uuid,text)') IS NOT NULL THEN
 RAISE EXCEPTION 'Strict inspection installation prerequisites rejected';END IF;
 IF (SELECT count(*) FROM (VALUES ('inspect_tenant_attempt','fd50113e38e311e70107c0834d41edd13df15c7b9932539e6c0f0ae951f4e40b'),('finalize_runtime_renewal','0da93986597efabc03eab88a084f34c3b4b97bda4fd3dfe73980982ef57f9256'),('attempt_jobs','519ad466932cdfd00a264cfa34f8dd7cc54d4abe1184d39ee574e9d39c8129e5'),('maintenance_jobs','3b501f0b5eb5afb93b92904fbf22f6bb5715cb26606953f168b0809573843fdc'),('reap_tenant_workers','54e97a4d66d3bd967b06b8cdd16b57b5a5da66dba94f5434edef1f414fdd9be5'),('prepare_runtime_renewal','3137742555bae2fdefff755410da0e7605c8e45891c0b256b12ca807acd99f15')) expected(function_name,body_hash) JOIN pg_namespace n ON n.nspname='provisioning_security' JOIN pg_proc f ON f.pronamespace=n.oid AND f.proname=expected.function_name WHERE encode(sha256(convert_to(f.prosrc,'UTF8')),'hex')=expected.body_hash)<>6 THEN RAISE EXCEPTION 'Inspection predecessor body differs from reviewed source';END IF;
END;$$;
CREATE INDEX credential_job_maintenance ON provisioning_security.credential_jobs(state,company_id,purpose) WHERE state<>'REVOKED';
\ir tenant_provisioning_inspection_capabilities.sql
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN
 REVOKE ALL ON FUNCTION provisioning_security.inspect_owned_tenant_schema(uuid,text) FROM PUBLIC;
 EXECUTE format('GRANT CREATE ON SCHEMA provisioning_security TO %I','hich_security_owner_'||suffix);
 EXECUTE format('ALTER FUNCTION provisioning_security.inspect_owned_tenant_schema(uuid,text) OWNER TO %I','hich_security_owner_'||suffix);
 EXECUTE format('REVOKE CREATE ON SCHEMA provisioning_security FROM %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.tenant_claim_quarantined(uuid,uuid) TO %I','hich_issuer_'||suffix);
END;$$;
COMMIT;
