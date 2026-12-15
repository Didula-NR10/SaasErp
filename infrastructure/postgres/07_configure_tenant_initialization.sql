-- Administrator-only ADDITIVE Stage 03 installation after central V40 and scripts 05/06.
-- One-time installation; no role/password replacement, existing schema adoption or tenant activation.
\set ON_ERROR_STOP on
BEGIN;
DO $$
BEGIN
 IF current_database() NOT IN ('hich_erp','hich_erp_test') OR current_user<>session_user
    OR session_user NOT IN ('hich_dev','postgres') OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user)
    OR current_setting('server_version_num')::int NOT BETWEEN 170000 AND 179999
    OR to_regclass('platform.tenant_registry') IS NULL
    OR to_regclass('provisioning_security.credential_jobs') IS NULL
    OR to_regprocedure('provisioning_security.initialize_tenant_foundation(uuid,uuid,uuid)') IS NOT NULL THEN
  RAISE EXCEPTION 'Tenant initialization installation prerequisites rejected';END IF;
END;$$;
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN
 EXECUTE format('GRANT USAGE ON SCHEMA platform TO %I','hich_issuer_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.reserve_tenant_resource(uuid,uuid,uuid) TO %I','hich_issuer_'||suffix);
 EXECUTE format('GRANT SELECT ON platform.tenant_registry,platform.tenant_product_resources,platform.tenant_migration_manifests TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT UPDATE(state,failure_code,initialized_at) ON platform.tenant_registry TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT UPDATE(state) ON platform.tenant_product_resources TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT INSERT ON platform.tenant_initialization_audit TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT INSERT ON provisioning_security.authority_requests TO %I','hich_security_owner_'||suffix);
END;$$;
\ir tenant_initialization_capabilities.sql
COMMIT;
