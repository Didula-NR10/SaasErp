-- Permit only Flyway's exact transactional history primary-key statement under the existing migration session fence.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout='1s'; SET LOCAL statement_timeout='15s';
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR current_user<>session_user OR session_user NOT IN ('hich_dev','postgres')
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user)
 OR (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='provisioning_security.fence_migration_ddl()'::regprocedure)
 IS DISTINCT FROM '40aadf67aa02a8eefbb74ef0b31fb79112ef9d349bec00642b0df08a3c526930'
 OR pg_get_userbyid((SELECT proowner FROM pg_proc WHERE oid='provisioning_security.fence_migration_ddl()'::regprocedure))<>('hich_security_owner_'||suffix)
 OR (SELECT proconfig FROM pg_proc WHERE oid='provisioning_security.fence_migration_ddl()'::regprocedure) IS DISTINCT FROM ARRAY['search_path=pg_catalog, pg_temp']
 OR EXISTS(SELECT FROM aclexplode(COALESCE((SELECT proacl FROM pg_proc WHERE oid='provisioning_security.fence_migration_ddl()'::regprocedure),acldefault('f',(SELECT proowner FROM pg_proc WHERE oid='provisioning_security.fence_migration_ddl()'::regprocedure)))) a WHERE a.grantee<>(SELECT proowner FROM pg_proc WHERE oid='provisioning_security.fence_migration_ddl()'::regprocedure))
 OR (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure)
 IS DISTINCT FROM '5f58e5abbb14e70ef1675066e41fb26ac98488af84cb2c5a8cd7dbf8acec7205'
 OR NOT EXISTS(SELECT FROM pg_event_trigger WHERE evtname='tenant_migration_start' AND evtenabled='O' AND evtowner=(SELECT oid FROM pg_roles WHERE rolname='hich_dev') AND evttags IS NULL AND evtevent='ddl_command_start' AND evtfoid='provisioning_security.fence_migration_ddl()'::regprocedure)
 THEN RAISE EXCEPTION 'Installed migration DDL fence predecessor changed';END IF;
END;$$;
CREATE OR REPLACE FUNCTION provisioning_security.fence_migration_ddl() RETURNS event_trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE company uuid;
BEGIN
 IF session_user !~ '^hich_[dt]_m_[0-9a-f]{32}_g[0-9]+$' THEN RETURN;END IF;
 company:=substring(session_user from '^hich_[dt]_m_([0-9a-f]{32})_g')::uuid;
 IF NOT EXISTS(SELECT FROM platform.tenant_registry WHERE company_id=company) THEN RETURN;END IF;
 PERFORM platform.enforce_tenant_migration_session();
 IF TG_TAG='ALTER TABLE' THEN
  IF regexp_replace(btrim(current_query()),';[[:space:]]*$','') <>
   format('ALTER TABLE "%s"."flyway_schema_history" ADD CONSTRAINT "flyway_schema_history_pk" PRIMARY KEY ("installed_rank")',
    'tenant_'||replace(company::text,'-','')) THEN
   RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unapproved tenant migration command';END IF;
  RETURN;
 END IF;
 IF TG_TAG NOT IN ('CREATE TABLE','CREATE INDEX','CREATE FUNCTION','GRANT','REVOKE','CREATE TRIGGER') THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unapproved tenant migration command';END IF;
END;$$;
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN
 IF (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='provisioning_security.fence_migration_ddl()'::regprocedure) IS DISTINCT FROM '135d8880b8c914ed2a33fd06b5bc6eacc7f48331e815f238d3c8c2d2f8ed8a6a'
 OR pg_get_userbyid((SELECT proowner FROM pg_proc WHERE oid='provisioning_security.fence_migration_ddl()'::regprocedure))<>('hich_security_owner_'||suffix)
 OR NOT (SELECT prosecdef FROM pg_proc WHERE oid='provisioning_security.fence_migration_ddl()'::regprocedure)
 OR (SELECT proconfig FROM pg_proc WHERE oid='provisioning_security.fence_migration_ddl()'::regprocedure) IS DISTINCT FROM ARRAY['search_path=pg_catalog, pg_temp']
 OR EXISTS(SELECT FROM aclexplode(COALESCE((SELECT proacl FROM pg_proc WHERE oid='provisioning_security.fence_migration_ddl()'::regprocedure),acldefault('f',(SELECT proowner FROM pg_proc WHERE oid='provisioning_security.fence_migration_ddl()'::regprocedure)))) a WHERE a.grantee<>(SELECT proowner FROM pg_proc WHERE oid='provisioning_security.fence_migration_ddl()'::regprocedure))
 OR NOT EXISTS(SELECT FROM pg_event_trigger WHERE evtname='tenant_migration_start' AND evtenabled='O' AND evtowner=(SELECT oid FROM pg_roles WHERE rolname='hich_dev') AND evttags IS NULL AND evtevent='ddl_command_start' AND evtfoid='provisioning_security.fence_migration_ddl()'::regprocedure)
 THEN RAISE EXCEPTION 'Corrected migration DDL fence authority changed';END IF;
END;$$;
COMMIT;
