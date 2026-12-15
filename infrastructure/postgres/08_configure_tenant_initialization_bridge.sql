-- Additive least-privilege bridge after Stage 03 installer 07; no applied source is edited.
\set ON_ERROR_STOP on
BEGIN;
DO $$
DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR current_user<>session_user
    OR NOT (session_user='hich_migrator_'||suffix OR
       (session_user IN ('hich_dev','postgres') AND (SELECT rolsuper FROM pg_roles WHERE rolname=current_user)))
    OR NOT EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
       WHERE n.nspname='provisioning_security' AND p.proname='initialize_tenant_foundation'
         AND pg_get_userbyid(p.proowner)='hich_security_owner_'||suffix)
    OR NOT EXISTS(SELECT FROM pg_roles WHERE rolname='hich_security_owner_'||suffix
       AND NOT rolcanlogin AND NOT rolsuper AND NOT rolinherit AND rolcreaterole) THEN
  RAISE EXCEPTION 'Tenant initialization bridge prerequisites rejected';END IF;
 -- The nested SECURITY DEFINER executes as the private owner, never as the HTTP/issuer caller.
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.reserve_tenant_resource(uuid,uuid,uuid) TO %I','hich_security_owner_'||suffix);
END;$$;
COMMIT;
