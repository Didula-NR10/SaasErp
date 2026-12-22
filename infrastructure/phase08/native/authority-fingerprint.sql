-- Existing Phase07 aggregate credential-fingerprint mechanism; administrator/container only.
-- Only an opaque digest leaves PostgreSQL. Function bodies are excluded; all authority is included.
\set ON_ERROR_STOP on
SELECT encode(sha256(convert_to(jsonb_build_array(
 (SELECT jsonb_agg(to_jsonb(role) ORDER BY role.oid) FROM pg_authid role),
 (SELECT jsonb_agg(to_jsonb(membership) ORDER BY membership.roleid,membership.member,membership.grantor) FROM pg_auth_members membership),
 (SELECT jsonb_agg(jsonb_build_array(oid,nspname,nspowner,nspacl) ORDER BY oid) FROM pg_namespace WHERE nspname NOT LIKE 'pg_temp%' AND nspname NOT LIKE 'pg_toast_temp%'),
 (SELECT jsonb_agg(jsonb_build_array(oid,datname,datdba,datacl) ORDER BY oid) FROM pg_database),
 (SELECT jsonb_agg(jsonb_build_array(oid,proowner,proacl,prosecdef,proconfig,proargtypes,prorettype,proretset) ORDER BY oid) FROM pg_proc WHERE pronamespace IN (SELECT oid FROM pg_namespace WHERE nspname IN ('platform','billing','provisioning_security','tenant_admission')) AND (:'required_state'<>'predecessor' OR oid<>COALESCE(to_regprocedure('tenant_admission.test_erp_core_history_count(uuid,text)')::oid,0::oid))),
 (SELECT jsonb_agg(to_jsonb(role_setting) ORDER BY role_setting.setdatabase,role_setting.setrole) FROM pg_db_role_setting role_setting),
 (SELECT jsonb_agg(to_jsonb(default_acl) ORDER BY default_acl.oid) FROM pg_default_acl default_acl)
 )::text,'UTF8')),'hex');
