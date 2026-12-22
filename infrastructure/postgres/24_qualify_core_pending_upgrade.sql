-- Additive correction only: installed23's pending-upgrade table column conflicts with a RETURNS TABLE output.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL search_path=pg_catalog,pg_temp;
SET LOCAL check_function_bodies=on;
SET LOCAL lock_timeout='1s'; SET LOCAL statement_timeout='15s';
DO $qualify$
DECLARE prior record;installed record;definition text;actual text;
BEGIN
 IF current_database()<>'hich_erp_test' OR current_user<>session_user OR session_user NOT IN ('hich_dev','hich_migrator_test')
 OR NOT EXISTS(SELECT FROM pg_roles r WHERE r.rolname=session_user AND
 ((r.rolname='hich_dev' AND r.rolsuper) OR (r.rolname='hich_migrator_test' AND NOT r.rolsuper AND NOT r.rolcreaterole AND NOT r.rolcreatedb AND NOT r.rolbypassrls AND NOT r.rolreplication AND NOT r.rolinherit)))
 OR current_setting('cluster_name')<>'sonar-6276bd6cbde1477fadc6df7bd80546c3'
 OR (CASE WHEN session_user='hich_dev' THEN current_setting('data_directory')<>'/var/lib/postgresql/data' ELSE host(inet_server_addr()) IS DISTINCT FROM '172.18.0.5' END)
 OR current_setting('server_version_num')::integer NOT BETWEEN 170000 AND 179999
 OR platform.central_history_fingerprint()<>'b17aed2818d055084943717e7839614e'
 OR billing.central_history_fingerprint()<>'e0c1598c8ae4259280c4a94851fc4d17'
 OR to_regprocedure('platform.try_reserve_tenant_physical(uuid,uuid)') IS NOT NULL
 OR EXISTS(SELECT FROM platform.company_profiles WHERE business_name='Phase07 native fixture')
 OR EXISTS(SELECT FROM platform.erp_core_upgrade_jobs)
 OR EXISTS(SELECT FROM platform.tenant_workers w WHERE tenant_admission.backend_matches(w.backend_pid,w.backend_start,'hich_provisioner_test'::name))
 THEN RAISE EXCEPTION 'Qualification repair target or checkpoint rejected';END IF;
 IF (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='provisioning_security.prepare_tenant_attempt(uuid,uuid)'::regprocedure)<>'f23a8275d7bd870187bcbefa89e19f6d6ac41ccb1dbe13fc9290dd64f7c42cb5'
 OR (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='provisioning_security.inspect_core_upgrade(uuid,uuid)'::regprocedure)<>'b0894f2008604d172026c061aa7f69092168f7cb38c5675b9956e9c25ca2cd1c'
 THEN RAISE EXCEPTION 'Installed23 prerequisites required; no earlier installation replay';END IF;
 SELECT * INTO STRICT prior FROM pg_proc WHERE oid='platform.reserve_tenant_resource(uuid,uuid,uuid)'::regprocedure;
 actual:=encode(sha256(convert_to(prior.prosrc,'UTF8')),'hex');
 IF actual NOT IN ('091c1f56d829b38ba98435c8b023b5b32dc84840415019b52e2d825e1da490fe','cfe9b4631f84ec62e2deac2339559c2cd3b6c20535af2f9fa08f4d40e1ad6bde')
 OR pg_get_userbyid(prior.proowner)<>'hich_migrator_test' OR NOT prior.prosecdef
 OR prior.proconfig IS DISTINCT FROM ARRAY['search_path=pg_catalog, pg_temp','lock_timeout=1s']
 OR NOT EXISTS(SELECT FROM pg_roles r WHERE r.oid=prior.proowner AND r.rolcanlogin AND NOT r.rolsuper AND NOT r.rolcreatedb AND NOT r.rolcreaterole AND NOT r.rolbypassrls AND NOT r.rolreplication AND NOT r.rolinherit)
 OR EXISTS(SELECT FROM aclexplode(COALESCE(prior.proacl,acldefault('f',prior.proowner))) a WHERE a.grantee=0 OR a.privilege_type<>'EXECUTE' OR a.grantor<>prior.proowner
   OR (a.grantee<>prior.proowner AND (a.is_grantable OR pg_get_userbyid(a.grantee) NOT IN ('hich_issuer_test','hich_security_owner_test'))))
 OR (SELECT count(*) FROM aclexplode(prior.proacl) a WHERE pg_get_userbyid(a.grantee) IN ('hich_issuer_test','hich_security_owner_test') AND NOT a.is_grantable AND a.privilege_type='EXECUTE' AND a.grantor=prior.proowner)<>2
 THEN RAISE EXCEPTION 'Qualification predecessor body or authority rejected';END IF;
 IF actual='cfe9b4631f84ec62e2deac2339559c2cd3b6c20535af2f9fa08f4d40e1ad6bde' THEN RETURN;END IF;
 definition:=replace(pg_get_functiondef(prior.oid),$old$ IF EXISTS(SELECT FROM platform.erp_core_upgrade_jobs WHERE company_id=c AND state NOT IN ('COMPLETED','QUARANTINED')) THEN RAISE EXCEPTION 'Independent core upgrade is pending';END IF;$old$,
 $new$ IF EXISTS(SELECT FROM platform.erp_core_upgrade_jobs pending_upgrade WHERE pending_upgrade.company_id=c AND pending_upgrade.state NOT IN ('COMPLETED','QUARANTINED')) THEN RAISE EXCEPTION 'Independent core upgrade is pending';END IF;$new$);
 EXECUTE definition;
 SELECT * INTO STRICT installed FROM pg_proc WHERE oid=prior.oid;
 IF encode(sha256(convert_to(installed.prosrc,'UTF8')),'hex')<>'cfe9b4631f84ec62e2deac2339559c2cd3b6c20535af2f9fa08f4d40e1ad6bde'
 OR (to_jsonb(installed)-'prosrc') IS DISTINCT FROM (to_jsonb(prior)-'prosrc')
 THEN RAISE EXCEPTION 'Qualification changed unexpected body or function metadata';END IF;
 PERFORM pg_catalog.plpgsql_validator(prior.oid);
END;$qualify$;
COMMIT;
