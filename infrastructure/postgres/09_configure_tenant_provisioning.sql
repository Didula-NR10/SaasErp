-- ADDITIVE administrator installation after platform V42/billing V33 and accepted scripts 05-08.
-- No customer activation, existing credential change, schema adoption, container restart or data deletion.
\set ON_ERROR_STOP on
BEGIN;
DO $$
DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR current_user<>session_user OR session_user NOT IN ('hich_dev','postgres')
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user)
 OR current_setting('server_version_num')::int NOT BETWEEN 170000 AND 179999
 OR to_regprocedure('billing.finalize_tenant_activation(uuid)') IS NULL
 OR to_regprocedure('tenant_admission.authorize_tenant_operation(uuid)') IS NULL
 OR to_regprocedure('provisioning_security.prepare_tenant_attempt(uuid,uuid)') IS NOT NULL
 OR EXISTS(SELECT FROM pg_roles WHERE rolname='hich_provisioner_'||suffix) THEN
  RAISE EXCEPTION 'Provisioning installation prerequisites rejected';END IF;
 EXECUTE format('CREATE ROLE %I NOLOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS CONNECTION LIMIT 2 PASSWORD NULL','hich_provisioner_'||suffix);
 EXECUTE format('ALTER ROLE %I SET idle_session_timeout=''45s''','hich_provisioner_'||suffix);
 EXECUTE format('GRANT CONNECT ON DATABASE %I TO %I',current_database(),'hich_provisioner_'||suffix);
 IF EXISTS(SELECT FROM pg_database d CROSS JOIN (VALUES('CONNECT'),('CREATE'),('TEMP')) p(privilege)
 WHERE d.datallowconn AND (d.datname<>current_database() OR p.privilege<>'CONNECT')
 AND has_database_privilege('hich_provisioner_'||suffix,d.oid,p.privilege)) THEN RAISE EXCEPTION 'Unexpected worker database authority';END IF;
 EXECUTE format('GRANT USAGE ON SCHEMA platform,billing TO %I','hich_provisioner_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.attach_tenant_worker(uuid),billing.claim_tenant_work(uuid),billing.read_tenant_activation_receipt(uuid,uuid),billing.retry_tenant_work(uuid,uuid,uuid) TO %I','hich_provisioner_'||suffix);
 EXECUTE format('GRANT USAGE ON SCHEMA billing,platform,tenant_admission TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.provisioning_identity(text),platform.reserve_tenant_resource(uuid,uuid,uuid),platform.quarantine_tenant_attempt(uuid),billing.lock_tenant_activation_authority(uuid,uuid),billing.provisioning_eligibility(uuid,uuid) TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.reserve_provisioning_nonce(uuid,text),platform.quarantine_tenant_attempt(uuid),billing.finalize_tenant_activation(uuid),billing.read_tenant_activation_receipt(uuid,uuid) TO %I','hich_issuer_'||suffix);
 EXECUTE format('GRANT SELECT ON platform.tenant_workers,platform.tenant_work_claims,platform.tenant_provisioning_attempts,platform.tenant_registry,platform.tenant_product_resources,platform.tenant_migration_manifests,billing.provisioning_outbox,billing.subscriptions,platform.catalog_products TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT SELECT,INSERT,UPDATE ON platform.tenant_provisioning_attempts TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT INSERT ON platform.tenant_provisioning_audit TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT UPDATE(state,manifest_version,manifest_digest) ON platform.tenant_product_resources TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT SELECT ON billing.subscription_periods,platform.auth_companies,platform.tenant_runtime_credentials TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT SELECT,INSERT,UPDATE ON platform.tenant_runtime_renewals TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT SELECT,DELETE ON platform.tenant_budget_instance TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT INSERT ON provisioning_security.credential_jobs TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT UPDATE(activation_permitted) ON provisioning_security.credential_jobs TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION tenant_admission.bind_provisioning_step(uuid),tenant_admission.authorize_tenant_operation(uuid) TO %I WITH GRANT OPTION','hich_security_owner_'||suffix);
END;$$;
\ir tenant_provisioning_capabilities.sql
DO $$
DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;f record;
BEGIN
 EXECUTE format('GRANT CREATE ON SCHEMA provisioning_security TO %I','hich_security_owner_'||suffix);
 FOR f IN SELECT p.oid::regprocedure signature,p.proname FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
 WHERE n.nspname='provisioning_security' AND p.proname IN ('prepare_tenant_attempt','attempt_jobs','close_unstaged_job','confirm_fenced_attempt','inspect_tenant_attempt','configure_migration_step','activate_tenant_attempt','maintenance_jobs','reap_tenant_workers','prepare_runtime_renewal','finalize_runtime_renewal') LOOP
  EXECUTE format('REVOKE ALL ON FUNCTION %s FROM PUBLIC',f.signature);
  EXECUTE format('ALTER FUNCTION %s OWNER TO %I',f.signature,'hich_security_owner_'||suffix);
  IF f.proname<>'activate_tenant_attempt' THEN EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO %I',f.signature,'hich_issuer_'||suffix);END IF;
 END LOOP;
 EXECUTE format('REVOKE CREATE ON SCHEMA provisioning_security FROM %I','hich_security_owner_'||suffix);
 -- Central migrator can compose only the fixed private activation/inspection functions.
 EXECUTE format('GRANT USAGE ON SCHEMA provisioning_security TO %I','hich_migrator_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION provisioning_security.activate_tenant_attempt(uuid),provisioning_security.inspect_tenant_attempt(uuid) TO %I','hich_migrator_'||suffix);
END;$$;
COMMIT;
