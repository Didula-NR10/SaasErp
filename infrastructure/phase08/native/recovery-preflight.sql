-- Minimal read-only authority guard before journal-scoped orphan recovery.
\set ON_ERROR_STOP on
BEGIN READ ONLY;
SET LOCAL search_path=pg_catalog,pg_temp;
DO $$ BEGIN
 IF current_database()<>'hich_erp_test' OR current_user<>session_user OR session_user<>'hich_dev'
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=session_user)
 OR current_setting('cluster_name')<>'sonar-6276bd6cbde1477fadc6df7bd80546c3'
 OR current_setting('data_directory')<>'/var/lib/postgresql/data'
 OR current_setting('server_version_num')::integer NOT BETWEEN 170000 AND 179999
 OR (SELECT max(version::integer) FROM platform.flyway_schema_history WHERE success AND version IS NOT NULL) IS DISTINCT FROM 48
 OR (SELECT max(version::integer) FROM billing.flyway_schema_history WHERE success AND version IS NOT NULL) IS DISTINCT FROM 35
 OR to_regprocedure('platform.try_reserve_tenant_physical(uuid,uuid)') IS NOT NULL
 THEN RAISE EXCEPTION 'Journal recovery target rejected';END IF;
 IF NOT EXISTS(SELECT FROM pg_proc p WHERE p.oid='tenant_admission.test_cleanup_provisioning_company(uuid)'::regprocedure
 AND encode(sha256(convert_to(p.prosrc,'UTF8')),'hex') IN ('047351d50390f5ad180cbc282784b08ef359132c621d0f08b9286cf8377928c7','81b2266b7fea40f623fd178c29e9ac9d13d686eef4810b831a5a9e5954a59031')
 AND pg_get_userbyid(p.proowner)='hich_dev' AND p.prosecdef AND p.proconfig=ARRAY['search_path=pg_catalog, pg_temp']
 AND NOT EXISTS(SELECT FROM aclexplode(p.proacl) a WHERE a.grantee<>p.proowner AND
 (a.is_grantable OR a.privilege_type<>'EXECUTE' OR pg_get_userbyid(a.grantee)<>'hich_tenant_credential_test_control')))
 OR NOT EXISTS(SELECT FROM pg_proc p WHERE p.oid='tenant_admission.test_revoke_provisioning_acl(uuid)'::regprocedure
 AND encode(sha256(convert_to(p.prosrc,'UTF8')),'hex')='2c4586c573b1305718f17238aabe0bc80b529da4cb762bf387e638fe086df6b4'
 AND pg_get_userbyid(p.proowner)='hich_security_owner_test' AND p.prosecdef AND p.proconfig=ARRAY['search_path=pg_catalog, pg_temp']
 AND NOT EXISTS(SELECT FROM aclexplode(p.proacl) a WHERE a.grantee<>p.proowner))
 THEN RAISE EXCEPTION 'Journal cleanup capability changed';END IF;
END;$$;
COMMIT;
