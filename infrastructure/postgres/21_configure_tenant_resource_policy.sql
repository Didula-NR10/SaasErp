-- Additive administrator installation ONLY after a recorded memory PASS and central V49.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout='1s'; SET LOCAL statement_timeout='15s';
DO $policy$
DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
 target regprocedure:='provisioning_security.manage_tenant_credential(uuid,text,text,text,bytea,bytea)'::regprocedure;
 prior record; installed record; definition text; runtime record;
BEGIN
 IF suffix IS NULL OR current_user<>session_user OR session_user NOT IN ('hich_dev','postgres')
  OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=session_user)
  OR to_regprocedure('platform.try_reserve_tenant_physical(uuid,uuid)') IS NULL THEN
  RAISE EXCEPTION 'Approved physical policy installation prerequisites rejected';
 END IF;
 SELECT prosrc,proowner,proacl,proconfig INTO prior FROM pg_proc WHERE oid=target;
 IF pg_get_userbyid(prior.proowner)<>'hich_security_owner_'||suffix
  OR encode(sha256(convert_to(prior.prosrc,'UTF8')),'hex')<>'e1ba83c231211b964fc0ffc7e75a545174a2653e2140dad75c1d6ce4c31c2da3' THEN
  RAISE EXCEPTION 'Credential issuer predecessor changed';
 END IF;
 definition:=replace(pg_get_functiondef(target),
  'CASE job.purpose WHEN ''RUNTIME'' THEN 2 ELSE 1 END',
  'CASE job.purpose WHEN ''RUNTIME'' THEN 8 ELSE 1 END');
 IF definition=pg_get_functiondef(target) THEN RAISE EXCEPTION 'Credential issuer policy replacement unavailable'; END IF;
 EXECUTE definition;
 SELECT proowner,proacl,proconfig INTO installed FROM pg_proc WHERE oid=target;
 IF installed.proowner IS DISTINCT FROM prior.proowner OR installed.proacl IS DISTINCT FROM prior.proacl
  OR installed.proconfig IS DISTINCT FROM prior.proconfig THEN
  RAISE EXCEPTION 'Credential issuer authority changed';
 END IF;
 -- Upgrade only attested, issued runtime generations in this deployment database.
 -- LOGIN, passwords, expiry and every privilege remain untouched.
 IF EXISTS(SELECT FROM provisioning_security.credential_jobs j
  WHERE j.purpose='RUNTIME' AND j.state IN ('STAGED','ACTIVE','DRAINING')
   AND NOT EXISTS(SELECT FROM pg_roles r WHERE r.rolname=provisioning_security.tenant_role_name(j.company_id,'runtime',j.generation))) THEN
  RAISE EXCEPTION 'Issued runtime role is missing';
 END IF;
 FOR runtime IN
  SELECT j.state,r.* FROM provisioning_security.credential_jobs j JOIN pg_roles r
   ON r.rolname=provisioning_security.tenant_role_name(j.company_id,'runtime',j.generation)
  WHERE j.purpose='RUNTIME' AND j.state IN ('STAGED','ACTIVE','DRAINING')
 LOOP
  IF runtime.rolsuper OR runtime.rolcreatedb OR runtime.rolcreaterole OR runtime.rolreplication
   OR runtime.rolbypassrls OR runtime.rolinherit OR runtime.rolconnlimit NOT IN (2,8)
   OR (runtime.state='ACTIVE') IS DISTINCT FROM runtime.rolcanlogin
   OR EXISTS(SELECT FROM pg_auth_members WHERE member=runtime.oid) THEN
   RAISE EXCEPTION 'Existing runtime role policy rejected';
  END IF;
  EXECUTE format('ALTER ROLE %I CONNECTION LIMIT 8',runtime.rolname);
 END LOOP;
END;$policy$;
COMMIT;
