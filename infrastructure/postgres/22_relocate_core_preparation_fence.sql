-- Additive TEST correction after installed21; preserve all migrations, identities and ACLs.
-- Move the same pending-upgrade denial into the existing migrator-owned reservation capability.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout='1s'; SET LOCAL statement_timeout='15s';
DO $repair$
DECLARE entry record;p record;definition text;actual text;expected_owner name;
BEGIN
 IF current_database()<>'hich_erp_test' OR current_user<>session_user OR session_user<>'hich_dev'
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=session_user)
 OR current_setting('cluster_name')<>'sonar-6276bd6cbde1477fadc6df7bd80546c3'
 OR (SELECT max(version::integer) FROM platform.flyway_schema_history WHERE success AND version IS NOT NULL) IS DISTINCT FROM 48
 OR (SELECT max(version::integer) FROM billing.flyway_schema_history WHERE success AND version IS NOT NULL) IS DISTINCT FROM 35
 OR to_regprocedure('platform.try_reserve_tenant_physical(uuid,uuid)') IS NOT NULL
 OR (SELECT array_agg(version ORDER BY installed_rank) FROM platform.erp_core_schema_history WHERE success) IS DISTINCT FROM ARRAY['0','1','2']::varchar[]
 OR EXISTS(SELECT FROM platform.erp_core_schema_history WHERE NOT success)
 OR has_schema_privilege('hich_security_owner_test','provisioning_security','CREATE')
 OR has_table_privilege('hich_security_owner_test','platform.erp_core_upgrade_jobs','SELECT')
 OR EXISTS(SELECT FROM platform.company_profiles WHERE business_name='Phase07 native fixture')
 OR EXISTS(SELECT FROM platform.erp_core_upgrade_jobs)
 OR EXISTS(SELECT FROM platform.tenant_workers w WHERE tenant_admission.backend_matches(w.backend_pid,w.backend_start,'hich_provisioner_test'::name))
 THEN RAISE EXCEPTION 'Core preparation repair target or checkpoint rejected';END IF;
 FOR entry IN SELECT * FROM (VALUES
 ('provisioning_security.prepare_tenant_attempt(uuid,uuid)',true,'9f57b8c16b8e54b41efce670eeb5ec1b1c3e9f59c2860b9c60dc7bba67fa8e93','f23a8275d7bd870187bcbefa89e19f6d6ac41ccb1dbe13fc9290dd64f7c42cb5'),
 ('platform.reserve_tenant_resource(uuid,uuid,uuid)',false,'24236c19153730a2b4e6d0bb1ee164eaf90bbc68336f9df2c1439ba8ca3b38f7','091c1f56d829b38ba98435c8b023b5b32dc84840415019b52e2d825e1da490fe')) approved(signature,security_owner,predecessor,successor) LOOP
  SELECT * INTO STRICT p FROM pg_proc WHERE oid=to_regprocedure(entry.signature);
  expected_owner:=CASE WHEN entry.security_owner THEN 'hich_security_owner_test' ELSE 'hich_migrator_test' END;
  actual:=encode(sha256(convert_to(p.prosrc,'UTF8')),'hex');
  IF actual IS DISTINCT FROM entry.predecessor OR pg_get_userbyid(p.proowner)<>expected_owner OR NOT p.prosecdef
  OR p.proconfig IS DISTINCT FROM CASE WHEN entry.security_owner THEN ARRAY['search_path=pg_catalog, pg_temp','createrole_self_grant=','lock_timeout=1s'] ELSE ARRAY['search_path=pg_catalog, pg_temp','lock_timeout=1s'] END
  OR NOT EXISTS(SELECT FROM pg_roles r WHERE r.oid=p.proowner AND NOT r.rolsuper AND NOT r.rolcreatedb AND NOT r.rolbypassrls
   AND NOT r.rolreplication AND NOT r.rolinherit AND r.rolcreaterole=entry.security_owner AND r.rolcanlogin=NOT entry.security_owner)
  OR EXISTS(SELECT FROM aclexplode(COALESCE(p.proacl,acldefault('f',p.proowner))) a
   WHERE a.grantee=0 OR a.privilege_type<>'EXECUTE' OR a.grantor<>p.proowner OR (a.grantee<>p.proowner AND
    (a.is_grantable OR NOT EXISTS(SELECT FROM pg_roles r WHERE r.oid=a.grantee AND
     (r.rolname='hich_issuer_test' OR (NOT entry.security_owner AND r.rolname='hich_security_owner_test'))))))
  OR NOT has_function_privilege('hich_issuer_test',entry.signature,'EXECUTE')
  OR (NOT entry.security_owner AND NOT has_function_privilege('hich_security_owner_test',entry.signature,'EXECUTE'))
  THEN RAISE EXCEPTION 'Core preparation repair predecessor rejected: %',entry.signature;END IF;
  definition:=pg_get_functiondef(p.oid);
  IF entry.security_owner THEN
   definition:=replace(definition,$old$
 IF EXISTS(SELECT FROM platform.erp_core_upgrade_jobs WHERE company_id=c AND state NOT IN ('COMPLETED','QUARANTINED')) THEN RAISE EXCEPTION 'Independent core upgrade is pending';END IF;$old$,'');
  ELSE
   definition:=replace(definition,$old$  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Verified tenant initialization eligibility rejected';END IF;$old$,$new$  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Verified tenant initialization eligibility rejected';END IF;
 IF EXISTS(SELECT FROM platform.erp_core_upgrade_jobs WHERE company_id=c AND state NOT IN ('COMPLETED','QUARANTINED')) THEN RAISE EXCEPTION 'Independent core upgrade is pending';END IF;$new$);
  END IF;
  EXECUTE definition;
  IF NOT EXISTS(SELECT FROM pg_proc installed WHERE installed.oid=p.oid
   AND encode(sha256(convert_to(installed.prosrc,'UTF8')),'hex')=entry.successor
   AND installed.proowner=p.proowner AND installed.prosecdef=p.prosecdef
   AND installed.proconfig IS NOT DISTINCT FROM p.proconfig AND installed.proacl IS NOT DISTINCT FROM p.proacl)
  THEN RAISE EXCEPTION 'Core preparation repair postcondition rejected: %',entry.signature;END IF;
 END LOOP;
END;$repair$;
COMMIT;
