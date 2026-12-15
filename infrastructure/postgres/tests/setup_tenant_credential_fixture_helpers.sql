-- TEST ONLY: run as administrator on the isolated/CI hich_erp_test database.
-- Never installed through production Flyway or the ordinary web process.
\set ON_ERROR_STOP on
BEGIN;
DO $$
BEGIN
 IF current_database()<>'hich_erp_test' OR session_user<>'hich_dev'
    OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user)
    OR to_regclass('provisioning_security.credential_jobs') IS NULL
    OR EXISTS(SELECT FROM pg_roles WHERE rolname='hich_tenant_credential_test_control') THEN
  RAISE EXCEPTION 'Credential fixture setup prerequisites rejected';END IF;
END;$$;
CREATE ROLE hich_tenant_credential_test_control LOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS CONNECTION LIMIT 2;
GRANT CONNECT ON DATABASE hich_erp_test TO hich_tenant_credential_test_control;
GRANT USAGE ON SCHEMA tenant_admission TO hich_tenant_credential_test_control;
\getenv fixture_password HICH_TENANT_FIXTURE_PASSWORD
\getenv issuer_password HICH_TENANT_ISSUER_PASSWORD
SET password_encryption='scram-sha-256';
ALTER ROLE hich_tenant_credential_test_control PASSWORD :'fixture_password';
ALTER ROLE hich_issuer_test LOGIN CONNECTION LIMIT 2 PASSWORD :'issuer_password';

CREATE FUNCTION tenant_admission.test_approve_credential(p_company uuid,p_purpose text,p_expires timestamptz)
RETURNS TABLE(job_id uuid,generation bigint,expires_at timestamptz)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE next_generation bigint;target_job uuid:=gen_random_uuid();
BEGIN
 IF current_database()<>'hich_erp_test' OR session_user<>'hich_tenant_credential_test_control'
    OR p_company IS NULL OR p_company::text !~ '^00000000-0000-0000-0000-000000000d(0[1-9]|1[0-2])$'
    OR p_purpose IS NULL OR p_purpose NOT IN ('RUNTIME','MIGRATION')
    OR p_expires IS NULL OR p_expires<clock_timestamp()+interval '1 minute'
    OR p_expires>clock_timestamp()+interval '24 hours' THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Fixture credential target rejected';END IF;
 PERFORM FROM provisioning_security.authority_requests r WHERE r.company_id=p_company FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Fixture foundation missing';END IF;
 SELECT COALESCE(max(j.generation),0)+1 INTO next_generation FROM provisioning_security.credential_jobs j WHERE j.company_id=p_company AND j.purpose=p_purpose;
 INSERT INTO provisioning_security.credential_jobs(job_id,company_id,purpose,generation,deadline,expires_at,activation_permitted,manifest_tables,manifest_sequences)
 VALUES(target_job,p_company,p_purpose,next_generation,clock_timestamp()+interval '40 seconds',p_expires,true,ARRAY['business_probe'],ARRAY['business_probe_id_seq']);
 RETURN QUERY SELECT target_job,next_generation,p_expires;
END;$$;
REVOKE ALL ON FUNCTION tenant_admission.test_approve_credential(uuid,text,timestamptz) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION tenant_admission.test_approve_credential(uuid,text,timestamptz) TO hich_tenant_credential_test_control;

CREATE FUNCTION tenant_admission.test_cleanup_instance(p_instance uuid)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF current_database()<>'hich_erp_test' OR session_user<>'hich_tenant_credential_test_control'
    OR p_instance::text !~ '^02d00000-' THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Fixture cleanup target rejected';END IF;
 PERFORM pg_stat_clear_snapshot();
 IF EXISTS(SELECT FROM pg_stat_activity WHERE application_name='hich-credential-control-'||p_instance::text)
    OR EXISTS(SELECT FROM platform.tenant_pool_physical p JOIN platform.tenant_pool_generation g ON g.token=p.pool
              WHERE g.instance=p_instance AND (p.backend_pid IS NULL OR EXISTS(SELECT FROM pg_stat_activity WHERE pid=p.backend_pid))) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Fixture capacity is not quiescent';END IF;
 DELETE FROM platform.tenant_pool_physical p USING platform.tenant_pool_generation g WHERE p.pool=g.token AND g.instance=p_instance;
 DELETE FROM platform.tenant_pool_generation WHERE instance=p_instance;
 DELETE FROM platform.tenant_pool_queue WHERE instance=p_instance;
 DELETE FROM platform.tenant_budget_instance WHERE id=p_instance;
END;$$;
REVOKE ALL ON FUNCTION tenant_admission.test_cleanup_instance(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION tenant_admission.test_cleanup_instance(uuid) TO hich_tenant_credential_test_control;
CREATE FUNCTION tenant_admission.test_capacity_snapshot()
RETURNS TABLE(instances bigint,generations bigint,physical bigint,queued bigint,live_tenant_sessions bigint)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF current_database()<>'hich_erp_test' OR session_user<>'hich_tenant_credential_test_control' THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Fixture snapshot authority rejected';END IF;
 PERFORM pg_stat_clear_snapshot();
 RETURN QUERY SELECT (SELECT count(*) FROM platform.tenant_budget_instance),
  (SELECT count(*) FROM (SELECT DISTINCT company,generation FROM platform.tenant_pool_generation) g),
  (SELECT count(*) FROM platform.tenant_pool_physical),(SELECT count(*) FROM platform.tenant_pool_queue),
  (SELECT count(*) FROM pg_stat_activity WHERE usename ~ '^hich_t_r_00000000000000000000000000000d(0[1-9]|1[0-2])_g[1-9][0-9]*$');
END;$$;
REVOKE ALL ON FUNCTION tenant_admission.test_capacity_snapshot() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION tenant_admission.test_capacity_snapshot() TO hich_tenant_credential_test_control;
COMMIT;
