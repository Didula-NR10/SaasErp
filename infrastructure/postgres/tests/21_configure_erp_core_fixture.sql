-- TEST-only additive cleanup compatibility. Separate installation authorization required.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout='1s'; SET LOCAL statement_timeout='15s';
DO $fixture$ DECLARE actual text;definition text; BEGIN
 IF current_database()<>'hich_erp_test' OR current_user<>session_user OR session_user NOT IN ('hich_dev','postgres')
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user) THEN RAISE EXCEPTION 'Core fixture installer scope rejected';END IF;
 IF NOT EXISTS(SELECT FROM pg_proc p WHERE p.oid='tenant_admission.test_cleanup_provisioning_company(uuid)'::regprocedure
 AND pg_get_userbyid(p.proowner)='hich_dev' AND p.prosecdef AND p.proconfig=ARRAY['search_path=pg_catalog, pg_temp']
 AND NOT EXISTS(SELECT FROM aclexplode(COALESCE(p.proacl,acldefault('f',p.proowner))) a WHERE a.grantee<>p.proowner
 AND NOT(a.grantee=(SELECT oid FROM pg_roles WHERE rolname='hich_tenant_credential_test_control') AND a.privilege_type='EXECUTE' AND NOT a.is_grantable)))
 THEN RAISE EXCEPTION 'Core fixture predecessor authority rejected';END IF;
 SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') INTO actual FROM pg_proc WHERE oid='tenant_admission.test_cleanup_provisioning_company(uuid)'::regprocedure;
 IF actual='047351d50390f5ad180cbc282784b08ef359132c621d0f08b9286cf8377928c7' THEN RETURN;END IF;
 IF actual<>'cf8ac3372a3747c556778b8f054e0c9e93d54603a2d5496ef10d8b2a0758637c' THEN RAISE EXCEPTION 'Core fixture predecessor changed';END IF;
 definition:=pg_get_functiondef('tenant_admission.test_cleanup_provisioning_company(uuid)'::regprocedure);
 definition:=replace(definition,$old$ IF EXISTS(
  SELECT FROM pg_database$old$,$new$ -- Core-only fixture ACL: validate exact migrator grantor before removing its dependency.
 IF EXISTS(SELECT FROM platform.erp_core_upgrade_jobs j JOIN platform.tenant_workers w ON w.id=j.worker
 WHERE j.company_id=p_company AND j.state NOT IN ('COMPLETED','QUARANTINED')
 AND tenant_admission.backend_matches(w.backend_pid,w.backend_start,'hich_provisioner_test'::name)) THEN
 RAISE EXCEPTION 'Close active core worker before cleanup';END IF;
 IF EXISTS(SELECT FROM pg_proc f CROSS JOIN LATERAL aclexplode(f.proacl) a JOIN pg_roles runtime ON runtime.oid=a.grantee
 WHERE f.oid='tenant_admission.authorize_erp_core_operation(text,text)'::regprocedure
 AND runtime.rolname ~ ('^hich_t_r_'||replace(p_company::text,'-','')||'_g[0-9]+$')
 AND (a.grantor<>(SELECT oid FROM pg_roles WHERE rolname='hich_migrator_test') OR a.privilege_type<>'EXECUTE' OR a.is_grantable))
 THEN RAISE EXCEPTION 'Unexpected core fixture authority ACL';END IF;
 FOR r IN SELECT rolname FROM pg_roles WHERE rolname ~ ('^hich_t_r_'||replace(p_company::text,'-','')||'_g[0-9]+$') LOOP
 EXECUTE format('REVOKE EXECUTE ON FUNCTION tenant_admission.authorize_erp_core_operation(text,text) FROM %I GRANTED BY hich_migrator_test',r.rolname);
 END LOOP;
 IF EXISTS(
  SELECT FROM pg_database$new$);
 definition:=replace(definition,$old$c.relname='tenant_resource_manifest'$old$,$new$c.relname IN ('tenant_resource_manifest','erp_core_readiness')$new$);
 EXECUTE definition;
 IF (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='tenant_admission.test_cleanup_provisioning_company(uuid)'::regprocedure) IS DISTINCT FROM '047351d50390f5ad180cbc282784b08ef359132c621d0f08b9286cf8377928c7' THEN RAISE EXCEPTION 'Core fixture successor rejected';END IF;
END;$fixture$;
COMMIT;
