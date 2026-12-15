-- Administrator-only additive downstream fencing. No existing credential or tenant data changes.
\set ON_ERROR_STOP on
BEGIN;
DO $$ BEGIN
 IF current_database() NOT IN ('hich_erp','hich_erp_test') OR current_user<>session_user
 OR session_user NOT IN ('hich_dev','postgres') OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user)
 OR to_regprocedure('platform.enforce_tenant_migration_session()') IS NULL
 OR to_regprocedure('provisioning_security.inspect_owned_tenant_schema(uuid,text)') IS NULL
 OR EXISTS(SELECT FROM pg_event_trigger WHERE evtname='tenant_migration_start') THEN
 RAISE EXCEPTION 'Execution fence prerequisites rejected';END IF;
 -- Existing customer histories require explicit reconciliation; never silently adopt them.
 IF EXISTS(SELECT FROM platform.tenant_registry r JOIN pg_namespace n ON n.nspname=r.schema_name
 JOIN pg_class c ON c.relnamespace=n.oid AND c.relname='flyway_schema_history'
 WHERE r.state<>'QUARANTINED') THEN RAISE EXCEPTION 'Existing registered history requires reconciliation';END IF;
END;$$;
CREATE FUNCTION provisioning_security.fence_migration_ddl() RETURNS event_trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE company uuid;
BEGIN
 IF session_user !~ '^hich_[dt]_m_[0-9a-f]{32}_g[0-9]+$' THEN RETURN;END IF;
 company:=substring(session_user from '^hich_[dt]_m_([0-9a-f]{32})_g')::uuid;
 IF NOT EXISTS(SELECT FROM platform.tenant_registry WHERE company_id=company) THEN RETURN;END IF;
 PERFORM platform.enforce_tenant_migration_session();
 IF TG_TAG NOT IN ('CREATE TABLE','CREATE INDEX','CREATE FUNCTION','GRANT','REVOKE','CREATE TRIGGER') THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unapproved tenant migration command';END IF;
END;$$;
CREATE FUNCTION provisioning_security.install_migration_history_fence() RETURNS event_trigger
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
  IF command.objid=to_regclass(format('%I.flyway_schema_history',schema_name)) THEN
   EXECUTE format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT TRUE, SET TRUE',owner_role,current_user);
   EXECUTE format('CREATE TRIGGER tenant_history_rows BEFORE INSERT OR UPDATE OR DELETE ON %I.flyway_schema_history FOR EACH ROW EXECUTE FUNCTION platform.guard_tenant_migration_history()',schema_name);
   EXECUTE format('CREATE TRIGGER tenant_history_truncate BEFORE TRUNCATE ON %I.flyway_schema_history FOR EACH STATEMENT EXECUTE FUNCTION platform.guard_tenant_migration_history()',schema_name);
   EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',owner_role,current_user,current_user);
  END IF;
 END LOOP;
END;$$;
REVOKE ALL ON FUNCTION provisioning_security.fence_migration_ddl(),provisioning_security.install_migration_history_fence() FROM PUBLIC;
\ir tenant_provisioning_execution_capabilities.sql
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;f regprocedure;
BEGIN
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.enforce_tenant_migration_session(),platform.guard_tenant_migration_history() TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT CREATE ON SCHEMA provisioning_security TO %I','hich_security_owner_'||suffix);
 FOREACH f IN ARRAY ARRAY['provisioning_security.fence_migration_ddl()'::regprocedure,'provisioning_security.install_migration_history_fence()'::regprocedure] LOOP
 EXECUTE format('ALTER FUNCTION %s OWNER TO %I',f,'hich_security_owner_'||suffix);
 END LOOP;
 EXECUTE format('REVOKE CREATE ON SCHEMA provisioning_security FROM %I','hich_security_owner_'||suffix);
END;$$;
CREATE EVENT TRIGGER tenant_migration_start ON ddl_command_start EXECUTE FUNCTION provisioning_security.fence_migration_ddl();
CREATE EVENT TRIGGER tenant_migration_history ON ddl_command_end EXECUTE FUNCTION provisioning_security.install_migration_history_fence();
COMMIT;
