-- Additive fixed metadata authority and narrowly scoped corrections after central V43/billing V34.
\set ON_ERROR_STOP on
BEGIN;
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR current_user<>session_user OR session_user NOT IN ('hich_dev','postgres')
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user)
 OR current_setting('server_version_num')::int NOT BETWEEN 170000 AND 179999
 OR to_regprocedure('platform.lock_runtime_renewal_authority(uuid)') IS NULL
 OR to_regprocedure('provisioning_security.prepare_tenant_attempt(uuid,uuid)') IS NULL
 OR EXISTS(SELECT FROM pg_roles WHERE rolname='hich_backend_attestor_'||suffix) THEN
  RAISE EXCEPTION 'Backend attestation installation prerequisites rejected';END IF;
 IF (SELECT count(*) FROM (VALUES ('prepare_tenant_attempt','19ff7057753071339776912a46e7aaaf2a9cfefeef8fdb4a595da5097f3783e8'),('reap_tenant_workers','58142fb9b76bd05b9b9a5095f266cf7cbb6d7c306ae2676740b6f4f0568c422f'),('prepare_runtime_renewal','2fdfc914c0eec799655479dd8c402f6958d260e14d83655e1eb4e8935239f9c0'),('finalize_runtime_renewal','58ba6f45a88d80e6cd5d6df0a87981f2f5fa74695863048ee7b4a02d446160d0')) expected(function_name,body_hash)
 JOIN pg_namespace n ON n.nspname='provisioning_security' JOIN pg_proc f ON f.pronamespace=n.oid AND f.proname=expected.function_name
 WHERE encode(sha256(convert_to(f.prosrc,'UTF8')),'hex')=expected.body_hash)<>4 THEN
 RAISE EXCEPTION 'Existing capability source differs from the reviewed predecessor';END IF;
 EXECUTE format('CREATE ROLE %I NOLOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD NULL','hich_backend_attestor_'||suffix);
 EXECUTE format('GRANT pg_read_all_stats TO %I WITH ADMIN FALSE, INHERIT TRUE, SET FALSE','hich_backend_attestor_'||suffix);
 EXECUTE format('GRANT USAGE,CREATE ON SCHEMA tenant_admission TO %I','hich_backend_attestor_'||suffix);
END;$$;
CREATE FUNCTION tenant_admission.current_backend_start() RETURNS timestamptz
LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
 SELECT backend_start FROM pg_stat_activity WHERE pid=pg_backend_pid() AND datid=(SELECT oid FROM pg_database WHERE datname=current_database());
$$;
CREATE FUNCTION tenant_admission.backend_matches(p_pid integer,p_start timestamptz,p_login name) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR p_login IS NULL OR NOT (p_login='hich_provisioner_'||suffix OR p_login='hich_issuer_'||suffix
 OR p_login::text ~ ('^hich_'||CASE suffix WHEN 'dev' THEN 'd' ELSE 't' END||'_[rm]_[0-9a-f]{32}_g[0-9]+$')) THEN RETURN false;END IF;
 PERFORM pg_stat_clear_snapshot();
 RETURN EXISTS(SELECT FROM pg_stat_activity WHERE pid=p_pid AND backend_start=p_start AND usename=p_login
 AND datid=(SELECT oid FROM pg_database WHERE datname=current_database()));
END;$$;
REVOKE ALL ON FUNCTION tenant_admission.current_backend_start(),tenant_admission.backend_matches(integer,timestamptz,name) FROM PUBLIC;
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN
 EXECUTE format('ALTER FUNCTION tenant_admission.current_backend_start() OWNER TO %I','hich_backend_attestor_'||suffix);
 EXECUTE format('ALTER FUNCTION tenant_admission.backend_matches(integer,timestamptz,name) OWNER TO %I','hich_backend_attestor_'||suffix);
 EXECUTE format('REVOKE CREATE ON SCHEMA tenant_admission FROM %I','hich_backend_attestor_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION tenant_admission.current_backend_start(),tenant_admission.backend_matches(integer,timestamptz,name) TO %I,%I','hich_migrator_'||suffix,'hich_security_owner_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.lock_runtime_renewal_authority(uuid) TO %I','hich_security_owner_'||suffix);
END;$$;
\ir tenant_provisioning_recovery_capabilities.sql
COMMIT;
