-- Additive correction for the installed migration history event trigger.
-- The definer cannot resolve a tenant-qualified regclass before inheriting its owner role.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout='1s';
SET LOCAL statement_timeout='15s';
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR current_user<>session_user OR session_user NOT IN ('hich_dev','postgres')
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user)
 OR (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure)
 IS DISTINCT FROM '70a70134270f638d12239956f20b6588bbcfe165717cd6c70e3f6cd9fdfe3e7d'
 OR pg_get_userbyid((SELECT proowner FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure))<>('hich_security_owner_' || suffix)
 OR (SELECT proconfig FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure)
 IS DISTINCT FROM ARRAY['search_path=pg_catalog, pg_temp','createrole_self_grant=']
 OR EXISTS(SELECT FROM aclexplode(COALESCE((SELECT proacl FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure),
 acldefault('f',(SELECT proowner FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure)))) a
 WHERE a.grantee<>(SELECT proowner FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure))
 OR NOT EXISTS(SELECT FROM pg_event_trigger WHERE evtname='tenant_migration_history' AND evtenabled='O'
 AND evtowner=(SELECT oid FROM pg_roles WHERE rolname='hich_dev') AND evttags IS NULL
 AND evtevent='ddl_command_end' AND evtfoid='provisioning_security.install_migration_history_fence()'::regprocedure)
 THEN RAISE EXCEPTION 'Installed migration history fence predecessor changed';END IF;
END;$$;
CREATE OR REPLACE FUNCTION provisioning_security.install_migration_history_fence() RETURNS event_trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET createrole_self_grant='' AS $$
DECLARE company uuid; schema_name text;owner_role name; command record;
BEGIN
 IF session_user !~ '^hich_[dt]_m_[0-9a-f]{32}_g[0-9]+$' OR TG_TAG<>'CREATE TABLE' THEN RETURN;END IF;
 company:=substring(session_user from '^hich_[dt]_m_([0-9a-f]{32})_g')::uuid;
 IF NOT EXISTS(SELECT FROM platform.tenant_registry WHERE company_id=company) THEN RETURN;END IF;
 PERFORM platform.enforce_tenant_migration_session();
 schema_name:='tenant_'||replace(company::text,'-','');
 owner_role:=provisioning_security.tenant_role_name(company,'owner',1);
 FOR command IN SELECT * FROM pg_event_trigger_ddl_commands() WHERE classid='pg_class'::regclass LOOP
  IF EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
   WHERE c.oid=command.objid AND n.nspname=schema_name AND c.relname='flyway_schema_history') THEN
   EXECUTE format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT TRUE, SET TRUE',owner_role,current_user);
   EXECUTE format('CREATE TRIGGER tenant_history_rows BEFORE INSERT OR UPDATE OR DELETE ON %I.flyway_schema_history FOR EACH ROW EXECUTE FUNCTION platform.guard_tenant_migration_history()',schema_name);
   EXECUTE format('CREATE TRIGGER tenant_history_truncate BEFORE TRUNCATE ON %I.flyway_schema_history FOR EACH STATEMENT EXECUTE FUNCTION platform.guard_tenant_migration_history()',schema_name);
   EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',owner_role,current_user,current_user);
  END IF;
 END LOOP;
END;$$;
DO $$ BEGIN
 IF (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure)
 IS DISTINCT FROM '5f58e5abbb14e70ef1675066e41fb26ac98488af84cb2c5a8cd7dbf8acec7205'
 OR pg_get_userbyid((SELECT proowner FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure))
 <> ('hich_security_owner_' || (CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END))
 OR NOT (SELECT prosecdef FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure)
 OR (SELECT proconfig FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure)
 IS DISTINCT FROM ARRAY['search_path=pg_catalog, pg_temp','createrole_self_grant=']
 OR EXISTS(SELECT FROM aclexplode(COALESCE((SELECT proacl FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure),
 acldefault('f',(SELECT proowner FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure)))) a
 WHERE a.grantee<>(SELECT proowner FROM pg_proc WHERE oid='provisioning_security.install_migration_history_fence()'::regprocedure))
 OR NOT EXISTS(SELECT FROM pg_event_trigger WHERE evtname='tenant_migration_history' AND evtenabled='O'
 AND evtowner=(SELECT oid FROM pg_roles WHERE rolname='hich_dev') AND evttags IS NULL
 AND evtevent='ddl_command_end' AND evtfoid='provisioning_security.install_migration_history_fence()'::regprocedure)
 THEN RAISE EXCEPTION 'Corrected migration history fence authority changed';END IF;
END;$$;
COMMIT;
