-- Administrator-only ADDITIVE installation after central V39, never rerun Stage 02C bootstrap.
\set ON_ERROR_STOP on
BEGIN;
DO $guard$
BEGIN
 IF current_database() NOT IN ('hich_erp','hich_erp_test') OR current_user<>session_user
    OR session_user NOT IN ('hich_dev','postgres')
    OR NOT (SELECT rolsuper FROM pg_catalog.pg_roles WHERE rolname=current_user)
    OR current_setting('server_version_num')::int NOT BETWEEN 170000 AND 179999
    OR to_regclass('platform.tenant_runtime_credentials') IS NULL
    OR to_regclass('provisioning_security.credential_jobs') IS NOT NULL THEN
  RAISE EXCEPTION 'Credential lifecycle bootstrap prerequisites rejected';
 END IF;
END;$guard$;
CREATE TABLE provisioning_security.credential_jobs (
 job_id uuid PRIMARY KEY,
 company_id uuid NOT NULL REFERENCES provisioning_security.authority_requests(company_id),
 purpose text NOT NULL CHECK(purpose IN ('RUNTIME','MIGRATION')),
 generation bigint NOT NULL CHECK(generation>0),
 deadline timestamptz NOT NULL,
 expires_at timestamptz NOT NULL,
 activation_permitted boolean NOT NULL DEFAULT false,
 disabled_xid xid8,
 manifest_tables text[] NOT NULL DEFAULT '{}',
 manifest_sequences text[] NOT NULL DEFAULT '{}',
 state text NOT NULL DEFAULT 'APPROVED' CHECK(state IN ('APPROVED','STAGED','ACTIVE','DRAINING','REVOKING','REVOKED')),
 UNIQUE(company_id,purpose,generation)
);
CREATE UNIQUE INDEX credential_job_one_active ON provisioning_security.credential_jobs(company_id,purpose) WHERE state='ACTIVE';
CREATE UNIQUE INDEX credential_job_one_draining ON provisioning_security.credential_jobs(company_id,purpose) WHERE state='DRAINING';
CREATE TABLE provisioning_security.migration_credential_envelopes (
 job_id uuid PRIMARY KEY REFERENCES provisioning_security.credential_jobs(job_id),
 key_version text NOT NULL CHECK(key_version ~ '^[a-zA-Z0-9_-]{1,64}$'),
 nonce bytea NOT NULL CHECK(octet_length(nonce)=12),
 ciphertext bytea NOT NULL CHECK(octet_length(ciphertext) BETWEEN 16 AND 1040)
);
REVOKE ALL ON provisioning_security.credential_jobs,provisioning_security.migration_credential_envelopes FROM PUBLIC;
DO $grants$
DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN
 EXECUTE format('ALTER TABLE provisioning_security.credential_jobs OWNER TO %I','hich_security_migrator_'||suffix);
 EXECUTE format('ALTER TABLE provisioning_security.migration_credential_envelopes OWNER TO %I','hich_security_migrator_'||suffix);
 EXECUTE format('GRANT SELECT ON provisioning_security.credential_jobs TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT UPDATE (state,disabled_xid) ON provisioning_security.credential_jobs TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT SELECT,INSERT ON provisioning_security.migration_credential_envelopes TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT USAGE ON SCHEMA platform TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT SELECT,INSERT,UPDATE ON platform.tenant_runtime_credentials TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT USAGE ON SCHEMA tenant_admission TO %I WITH GRANT OPTION','hich_security_owner_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION tenant_admission.bind_runtime_connection(uuid) TO %I WITH GRANT OPTION','hich_security_owner_'||suffix);
END;$grants$;
\ir tenant_credential_capabilities.sql
COMMIT;
