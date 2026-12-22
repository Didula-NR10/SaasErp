-- TEST-only additive correction: preserve cleanup scope and count history through the fixture identity.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL search_path=pg_catalog,pg_temp;
SET LOCAL lock_timeout='1s'; SET LOCAL statement_timeout='15s';
DO $fixture$
DECLARE prior record;installed record;actual text;definition text;
BEGIN
 IF current_database()<>'hich_erp_test' OR current_user<>session_user OR session_user<>'hich_dev'
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=session_user)
 OR current_setting('cluster_name')<>'sonar-6276bd6cbde1477fadc6df7bd80546c3'
 OR current_setting('data_directory')<>'/var/lib/postgresql/data'
 OR EXISTS(SELECT FROM platform.tenant_workers w WHERE tenant_admission.backend_matches(w.backend_pid,w.backend_start,'hich_provisioner_test'::name))
 OR (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='platform.reserve_tenant_resource(uuid,uuid,uuid)'::regprocedure)<>'cfe9b4631f84ec62e2deac2339559c2cd3b6c20535af2f9fa08f4d40e1ad6bde'
 THEN RAISE EXCEPTION 'TEST fixture correction scope rejected';END IF;
 SELECT * INTO STRICT prior FROM pg_proc WHERE oid='tenant_admission.test_cleanup_provisioning_company(uuid)'::regprocedure;
 actual:=encode(sha256(convert_to(prior.prosrc,'UTF8')),'hex');
 IF actual NOT IN ('047351d50390f5ad180cbc282784b08ef359132c621d0f08b9286cf8377928c7','81b2266b7fea40f623fd178c29e9ac9d13d686eef4810b831a5a9e5954a59031')
 OR pg_get_userbyid(prior.proowner)<>'hich_dev' OR NOT prior.prosecdef OR prior.proconfig IS DISTINCT FROM ARRAY['search_path=pg_catalog, pg_temp']
 OR EXISTS(SELECT FROM aclexplode(prior.proacl) a WHERE a.grantee=0 OR a.privilege_type<>'EXECUTE' OR a.grantor<>prior.proowner OR (a.grantee<>prior.proowner AND (a.is_grantable OR pg_get_userbyid(a.grantee)<>'hich_tenant_credential_test_control')))
 THEN RAISE EXCEPTION 'TEST cleanup predecessor authority rejected';END IF;
 IF actual='047351d50390f5ad180cbc282784b08ef359132c621d0f08b9286cf8377928c7' THEN
  definition:=replace(pg_get_functiondef(prior.oid),$old$FROM %I GRANTED BY hich_migrator_test',r.rolname$old$,$new$FROM %I',r.rolname$new$);
  EXECUTE definition;
  SELECT * INTO STRICT installed FROM pg_proc WHERE oid=prior.oid;
  IF encode(sha256(convert_to(installed.prosrc,'UTF8')),'hex')<>'81b2266b7fea40f623fd178c29e9ac9d13d686eef4810b831a5a9e5954a59031'
  OR (to_jsonb(installed)-'prosrc') IS DISTINCT FROM (to_jsonb(prior)-'prosrc') THEN RAISE EXCEPTION 'TEST cleanup postcondition rejected';END IF;
 END IF;
 IF to_regprocedure('tenant_admission.test_erp_core_history_count(uuid,text)') IS NULL THEN
  EXECUTE $ddl$CREATE FUNCTION tenant_admission.test_erp_core_history_count(p_company uuid,p_version text) RETURNS integer
  LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $history$
DECLARE target_schema text;result integer;
BEGIN
 IF current_database()<>'hich_erp_test' OR session_user<>'hich_tenant_credential_test_control'
 OR p_company IS NULL OR p_company::text !~ '^04a00000-' OR p_version NOT IN ('1','2','3') OR p_version IS NULL
 OR NOT EXISTS(SELECT FROM platform.company_profiles p JOIN platform.auth_companies c ON c.id=p.company_id
   WHERE p.company_id=p_company AND p.business_name='Phase07 native fixture' AND c.hostname='phase07-'||p_company||'.example.test')
 THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Owned TEST history scope rejected';END IF;
 target_schema:='tenant_'||replace(p_company::text,'-','');
 IF NOT EXISTS(SELECT FROM pg_namespace n WHERE n.nspname=target_schema AND pg_get_userbyid(n.nspowner)='hich_t_o_'||replace(p_company::text,'-',''))
 THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Owned TEST history schema rejected';END IF;
 EXECUTE format('SELECT count(*) FROM %I.flyway_schema_history WHERE success AND version=$1',target_schema) INTO result USING p_version;
 RETURN result;
END;
$history$;$ddl$;
  REVOKE ALL ON FUNCTION tenant_admission.test_erp_core_history_count(uuid,text) FROM PUBLIC;
  GRANT EXECUTE ON FUNCTION tenant_admission.test_erp_core_history_count(uuid,text) TO hich_tenant_credential_test_control;
 END IF;
 SELECT * INTO STRICT installed FROM pg_proc WHERE oid='tenant_admission.test_erp_core_history_count(uuid,text)'::regprocedure;
 IF encode(sha256(convert_to(installed.prosrc,'UTF8')),'hex')<>'2925308ff70c8a08f0f3c897632616279d4e6aaff292bf5effdbfcddd9e780cd'
 OR pg_get_userbyid(installed.proowner)<>'hich_dev' OR NOT installed.prosecdef OR installed.provolatile<>'s'
 OR installed.proconfig IS DISTINCT FROM ARRAY['search_path=pg_catalog, pg_temp']
 OR EXISTS(SELECT FROM aclexplode(installed.proacl) a WHERE a.grantee=0 OR a.privilege_type<>'EXECUTE' OR a.grantor<>installed.proowner OR (a.grantee<>installed.proowner AND (a.is_grantable OR pg_get_userbyid(a.grantee)<>'hich_tenant_credential_test_control')))
 OR NOT EXISTS(SELECT FROM aclexplode(installed.proacl) a WHERE pg_get_userbyid(a.grantee)='hich_tenant_credential_test_control' AND NOT a.is_grantable AND a.grantor=installed.proowner AND a.privilege_type='EXECUTE')
 THEN RAISE EXCEPTION 'TEST history helper body or authority rejected';END IF;
 PERFORM pg_catalog.plpgsql_validator(installed.oid);
END;$fixture$;
COMMIT;
