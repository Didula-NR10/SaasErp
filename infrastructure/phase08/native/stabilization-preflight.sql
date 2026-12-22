-- Exact installed-state contract; no mutation or privilege repair. Run after journal-scoped cleanup.
\set ON_ERROR_STOP on
BEGIN READ ONLY;
SET LOCAL search_path=pg_catalog,pg_temp;
SET LOCAL statement_timeout='15s'; SET LOCAL lock_timeout='1s';SET LOCAL check_function_bodies=on;
SELECT set_config('hich.phase08.required_state', :'required_state',true);
DO $audit$ DECLARE contract record;catalog record;ownerrole record;state text;prepare text;reserve text;inspect text;
BEGIN
 IF current_database()<>'hich_erp_test' OR current_user<>session_user OR session_user<>'hich_dev'
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=session_user)
 OR current_setting('cluster_name')<>'sonar-6276bd6cbde1477fadc6df7bd80546c3'
 OR current_setting('data_directory')<>'/var/lib/postgresql/data'
 OR current_setting('server_version_num')::integer NOT BETWEEN 170000 AND 179999
 OR current_setting('hich.phase08.required_state') NOT IN ('known','stabilized')
 OR platform.central_history_fingerprint()<>'b17aed2818d055084943717e7839614e'
 OR billing.central_history_fingerprint()<>'e0c1598c8ae4259280c4a94851fc4d17'
 OR (SELECT max(version::integer) FROM platform.flyway_schema_history WHERE success AND version IS NOT NULL) IS DISTINCT FROM 48
 OR (SELECT max(version::integer) FROM billing.flyway_schema_history WHERE success AND version IS NOT NULL) IS DISTINCT FROM 35
 OR to_regprocedure('platform.try_reserve_tenant_physical(uuid,uuid)') IS NOT NULL
 OR to_regprocedure('platform.next_tenant_idle_reclaim(uuid)') IS NOT NULL
 OR (SELECT count(*) FROM platform.erp_core_schema_history)<>3
 OR (SELECT count(*) FROM platform.erp_core_schema_history WHERE success AND installed_by='hich_migrator_test' AND
 ((version='0' AND type='BASELINE' AND checksum IS NULL) OR (version='1' AND script='V1__erp_core_control.sql' AND checksum=355923950) OR (version='2' AND script='V2__independent_core_upgrades.sql' AND checksum=-1342274112)))<>3
 THEN RAISE EXCEPTION 'Original TEST identity or installed V48/V35/core history rejected';END IF;
 IF EXISTS(SELECT FROM platform.company_profiles WHERE business_name='Phase07 native fixture')
 OR EXISTS(SELECT FROM platform.erp_core_upgrade_jobs) OR EXISTS(SELECT FROM platform.erp_core_readiness)
 OR EXISTS(SELECT FROM platform.erp_core_upgrade_receipts)
 OR EXISTS(SELECT FROM platform.tenant_workers w WHERE tenant_admission.backend_matches(w.backend_pid,w.backend_start,'hich_provisioner_test'::name))
 THEN RAISE EXCEPTION 'Owned/unrelated native state remains; recover only the protected run journal';END IF;
 IF (SELECT count(*) FROM (VALUES ('hich_migrator_test',false),('hich_issuer_test',false),('hich_provisioner_test',false),('hich_tenant_credential_test_control',false),('hich_runtime_test',true)) caller_spec(name,inherit)
 JOIN pg_roles caller_role ON caller_role.rolname=caller_spec.name WHERE caller_role.rolcanlogin AND caller_role.rolinherit=caller_spec.inherit AND NOT caller_role.rolsuper AND NOT caller_role.rolcreaterole
 AND NOT caller_role.rolcreatedb AND NOT caller_role.rolreplication AND NOT caller_role.rolbypassrls)<>5 THEN RAISE EXCEPTION 'Native caller role authority changed';END IF;
 IF has_schema_privilege('hich_security_owner_test','provisioning_security','CREATE')
 OR has_table_privilege('hich_security_owner_test','platform.erp_core_upgrade_jobs','SELECT')
 OR EXISTS(SELECT FROM pg_auth_members m JOIN pg_roles owner ON owner.oid=m.roleid JOIN pg_roles member ON member.oid=m.member
 WHERE member.rolname='hich_security_owner_test' AND owner.rolname ~ '^hich_t_o_' AND (m.inherit_option OR m.set_option))
 THEN RAISE EXCEPTION 'Unexpected temporary or raw core-table authority';END IF;
 FOR contract IN SELECT * FROM (VALUES
 ('platform.authorize_erp_core_operation(text,text)',ARRAY['021b89dfa1bead5a4c48db954be7e22b9d80c3a4fceac29b68f26a8487bd4d2b']::text[],'hich_migrator_test','L',NULL,false,'boolean',false,'plpgsql',ARRAY['p_feature','p_digest']::text[]),
 ('platform.erp_core_attempt_ready(uuid)',ARRAY['9b5c1b219e93e931ebc8b8c024031214d3bfc92a583af41363d9c21526ac3af8']::text[],'hich_migrator_test','P','hich_issuer_test',false,'boolean',false,'plpgsql',ARRAY['p_attempt']::text[]),
 ('platform.invalidate_erp_core_attempt(uuid)',ARRAY['327dd5f044fe301561368b2064573e2141ca76bf7c5909261142624c5f3254a1']::text[],'hich_migrator_test','L','hich_issuer_test',false,'void',false,'plpgsql',ARRAY['p_attempt']::text[]),
 ('platform.audit_erp_core_upgrade(uuid,text)',ARRAY['4b8f30f5e0d2ddcd3b0e1f59ec88977bb6be62eff137ece37a006826b04e88ac']::text[],'hich_migrator_test','P',NULL,false,'void',false,'sql',ARRAY['p_job','p_action']::text[]),
 ('platform.erp_core_upgrade_eligible(uuid,text)',ARRAY['10cfc985c87f0c53a15cd8ae0b45e690cfb6e4daaa800448d0e36ffdd894640a']::text[],'hich_migrator_test','P',NULL,false,'boolean',false,'sql',ARRAY['p_company','p_product']::text[]),
 ('platform.lock_erp_core_authority(uuid,text)',ARRAY['c42d9376cf3a065feeca7e1b3b95bff2279eef5b161f099b634eb7c06a1aed38']::text[],'hich_migrator_test','L',NULL,false,'boolean',false,'plpgsql',ARRAY['p_company','p_product']::text[]),
 ('platform.claim_erp_core_upgrade(uuid)',ARRAY['803bbfd6e3c131843d1fe98d98b4c177aa0c4dfd0ed258e5e0baf0292c475955']::text[],'hich_migrator_test','L','hich_provisioner_test',false,'platform.erp_core_upgrade_jobs',true,'plpgsql',ARRAY['p_worker']::text[]),
 ('platform.lock_erp_core_upgrade(uuid,uuid)',ARRAY['b54b5e3e7c2fc0705041fc6dd298293738ef3b403979c836b18220719e6006a5']::text[],'hich_migrator_test','L','hich_security_owner_test',false,'platform.erp_core_upgrade_jobs',false,'plpgsql',ARRAY['p_job','p_token']::text[]),
 ('platform.prepare_erp_core_upgrade(uuid,uuid,uuid,bigint)',ARRAY['9044a4b25e0719accd9f5370f9db3f03c7800895c68403fa4c4b069b7c5cf149']::text[],'hich_migrator_test','P','hich_security_owner_test',false,'void',false,'plpgsql',ARRAY['p_job','p_token','p_credential','p_generation']::text[]),
 ('platform.start_erp_core_upgrade(uuid,uuid,integer)',ARRAY['e5e68448843c9bb9bbf24a2bb49838e85939362ced7a7413736a67062122fd9f']::text[],'hich_migrator_test','P','hich_issuer_test',false,'uuid',false,'plpgsql',ARRAY['p_job','p_token','p_remaining']::text[]),
 ('platform.erp_core_upgrade_ready(uuid,uuid)',ARRAY['2adaf7a9b751225808c7aed435c57d5a003f0b38bd9f3c69a3379f45a02267df']::text[],'hich_migrator_test','P','hich_security_owner_test',false,'boolean',false,'plpgsql',ARRAY['p_job','p_token']::text[]),
 ('platform.bind_erp_core_upgrade(uuid)',ARRAY['b341eff3c3d6d56fb857f56bd0c0449f478070d511b841172cd65585f1ff6030']::text[],'hich_migrator_test','L',NULL,false,'boolean',false,'plpgsql',ARRAY['p_job']::text[]),
 ('platform.enforce_erp_core_migration()',ARRAY['fd0f7147ddca8012039743da7f86cb5e1afd9a7e8ad7a22a53ac7277fd2748b3']::text[],'hich_migrator_test','L',NULL,false,'void',false,'plpgsql',ARRAY[]::text[]),
 ('platform.reserve_erp_core_nonce(uuid,text)',ARRAY['a53f80ef71c9eec4b46b39b38e618d9ded62d0248036ef1e95243f89b89b49d3']::text[],'hich_migrator_test','P','hich_issuer_test',false,'bytea',false,'plpgsql',ARRAY['p_credential','p_version']::text[]),
 ('tenant_admission.authorize_erp_core_operation(text,text)',ARRAY['b4024e9a5094144fb1b329832cea042e5cfe4b7efb02510f0093061720431596']::text[],'hich_migrator_test','P',NULL,false,'boolean',false,'sql',ARRAY['p_feature','p_digest']::text[]),
 ('platform.grant_erp_core_runtime(uuid)',ARRAY['618614223c9d9af123997a8e5f72bd83528616e50804339c0271cf5cf3686170']::text[],'hich_migrator_test','P','hich_security_owner_test',false,'boolean',false,'plpgsql',ARRAY['p_company']::text[]),
 ('platform.attest_erp_core_readiness(uuid,boolean)',ARRAY['0f54c080ee4ac1dce1edbe891ea413e7c0e4c4de3a2c3f235b259d62e55b6eb1']::text[],'hich_migrator_test','L','hich_security_owner_test',false,'void',false,'plpgsql',ARRAY['p_company','p_ready']::text[]),
 ('platform.finish_erp_core_upgrade(uuid,uuid,text)',ARRAY['6c534352ebe10b1bd57991ad558c6e2a574e11c36219d8f5b66e25a327974f8f']::text[],'hich_migrator_test','P','hich_security_owner_test',false,'void',false,'plpgsql',ARRAY['p_job','p_token','p_outcome']::text[]),
 ('platform.quarantine_erp_core_integrity(uuid,uuid)',ARRAY['265a3040ae6a7fcdcb74794d2a0cbdf6202ec8857fa943c89e05bad34440202a']::text[],'hich_migrator_test','L','hich_security_owner_test',false,'void',false,'plpgsql',ARRAY['p_job','p_token']::text[]),
 ('platform.erp_core_upgrade_receipt(uuid,uuid)',ARRAY['6f23018f4f272c1abb0160829e81bbabf39b8dda53821cc8871c8eec228cd8c0']::text[],'hich_migrator_test','P','hich_issuer_test',false,'text',false,'plpgsql',ARRAY['p_job','p_token']::text[]),
 ('provisioning_security.prepare_core_upgrade(uuid,uuid)',ARRAY['e81edb882937246e5795d0f4c8130cab64f3bbbd1392ef1a6844385f4c130258']::text[],'hich_security_owner_test','S','hich_issuer_test',false,'uuid',false,'plpgsql',ARRAY['p_job','p_token']::text[]),
 ('provisioning_security.configure_core_upgrade(uuid,uuid)',ARRAY['ac1524253965b725ffd41ee4d7eb8c7de9690f95b4f6df85fde94ca359619397']::text[],'hich_security_owner_test','S','hich_issuer_test',false,'void',false,'plpgsql',ARRAY['p_job','p_token']::text[]),
 ('provisioning_security.inspect_core_upgrade(uuid,uuid)',ARRAY['2e79fe13a1d60da05a8a49e5bb2db5cb0f95090e1ed9c0b4a60b31a27141c325','b0894f2008604d172026c061aa7f69092168f7cb38c5675b9956e9c25ca2cd1c']::text[],'hich_security_owner_test','S','hich_issuer_test',false,'text',false,'plpgsql',ARRAY['p_job','p_token']::text[]),
 ('provisioning_security.finish_core_upgrade(uuid,uuid,text)',ARRAY['634829c1ddccd33e1f51475c6444ccc537b1eac1da5d15e3e96c5b9d2fc666fe']::text[],'hich_security_owner_test','S','hich_issuer_test',false,'void',false,'plpgsql',ARRAY['p_job','p_token','p_outcome']::text[]),
 ('platform.guard_tenant_migration_history()',ARRAY['490d99a5ba55948c14622da0ace752af8218aa66586adfcf29d0b0d23e662d09']::text[],'hich_migrator_test','P','hich_security_owner_test',false,'trigger',false,'plpgsql',ARRAY[]::text[]),
 ('provisioning_security.inspect_owned_tenant_schema(uuid,text)',ARRAY['556e35c3e9edba7957df88f75a179b9d4a893d057f1c38eeb201924e7cecc939']::text[],'hich_security_owner_test','S',NULL,false,'text',false,'plpgsql',ARRAY['p_company','p_digest']::text[]),
 ('provisioning_security.activate_tenant_attempt(uuid)',ARRAY['9ac7d01d2b41cd68aa287f154006d648cf497ac7db503475bc08bf22e7420371']::text[],'hich_security_owner_test','S','hich_migrator_test',false,'void',false,'plpgsql',ARRAY['p_attempt']::text[]),
 ('provisioning_security.finalize_runtime_renewal(uuid)',ARRAY['b0c76ae8cf7c924d06b48c561d02652ea57a10566b733e3e6ee3690be0058ba0']::text[],'hich_security_owner_test','S','hich_issuer_test',false,'void',false,'plpgsql',ARRAY['p_job']::text[]),
 ('tenant_admission.bind_provisioning_step(uuid)',ARRAY['c19b16dfe52c494d9d210137d41e1e2e9451e52ceee7573cf9d2b04ce90e605b']::text[],'hich_migrator_test','L','hich_security_owner_test',true,'boolean',false,'plpgsql',ARRAY['p_attempt']::text[]),
 ('platform.enforce_tenant_migration_session()',ARRAY['1220cbea239118de7e5125542f8be3064f429ed03f95296bedfd483304b029e8']::text[],'hich_migrator_test','L','hich_security_owner_test',false,'void',false,'plpgsql',ARRAY[]::text[]),
 ('provisioning_security.prepare_tenant_attempt(uuid,uuid)',ARRAY['9f57b8c16b8e54b41efce670eeb5ec1b1c3e9f59c2860b9c60dc7bba67fa8e93','f23a8275d7bd870187bcbefa89e19f6d6ac41ccb1dbe13fc9290dd64f7c42cb5']::text[],'hich_security_owner_test','S','hich_issuer_test',false,'platform.tenant_provisioning_attempts',true,'plpgsql',ARRAY['p_event','p_token']::text[]),
 ('billing.claim_tenant_work(uuid)',ARRAY['fecbcae1c7a73f658fc4c2f456eef15272dab2a3de5b2ce91b3a60c9d39e8e03']::text[],'hich_migrator_test','L','hich_provisioner_test',false,'record',true,'plpgsql',ARRAY['p_worker','event_id','claim_token']::text[]),
 ('platform.reserve_tenant_resource(uuid,uuid,uuid)',ARRAY['24236c19153730a2b4e6d0bb1ee164eaf90bbc68336f9df2c1439ba8ca3b38f7','091c1f56d829b38ba98435c8b023b5b32dc84840415019b52e2d825e1da490fe','cfe9b4631f84ec62e2deac2339559c2cd3b6c20535af2f9fa08f4d40e1ad6bde']::text[],'hich_migrator_test','L','hich_issuer_test',false,'record',true,'plpgsql',ARRAY['p_event','p_token','p_correlation','company_id','schema_name','foundation_job','generation','foundation_state','product_code','resource_state','manifest_digest','lease_until']::text[])
 ) expected(signature,hashes,owner_name,config,executor,bind_function,return_type,returns_set,language,arg_names) LOOP
  SELECT * INTO catalog FROM pg_proc WHERE oid=to_regprocedure(contract.signature);
  IF NOT FOUND THEN RAISE EXCEPTION 'Missing native function: %',contract.signature;END IF;
  SELECT * INTO STRICT ownerrole FROM pg_roles WHERE oid=catalog.proowner;
  IF NOT (encode(sha256(convert_to(catalog.prosrc,'UTF8')),'hex')=ANY(contract.hashes)) OR ownerrole.rolname<>contract.owner_name
  OR NOT catalog.prosecdef OR catalog.prokind<>'f' OR catalog.proisstrict OR catalog.proleakproof OR catalog.provolatile<>'v' OR catalog.proparallel<>'u'
  OR catalog.pronargdefaults<>0 OR catalog.prorettype<>to_regtype(contract.return_type) OR catalog.proretset<>contract.returns_set
  OR COALESCE(catalog.proargnames,ARRAY[]::text[])<>contract.arg_names
  OR (SELECT lanname FROM pg_language WHERE oid=catalog.prolang)<>contract.language
  OR catalog.proconfig IS DISTINCT FROM (CASE contract.config WHEN 'S' THEN ARRAY['search_path=pg_catalog, pg_temp','createrole_self_grant=','lock_timeout=1s'] WHEN 'L' THEN ARRAY['search_path=pg_catalog, pg_temp','lock_timeout=1s'] ELSE ARRAY['search_path=pg_catalog, pg_temp'] END)
  OR ownerrole.rolsuper OR ownerrole.rolcreatedb OR ownerrole.rolbypassrls OR ownerrole.rolreplication OR ownerrole.rolinherit
  OR ownerrole.rolcreaterole<>(contract.config='S') OR ownerrole.rolcanlogin<>(contract.config<>'S')
  THEN RAISE EXCEPTION 'Native function body/type/owner/configuration rejected: %',contract.signature;END IF;
  IF EXISTS(SELECT FROM aclexplode(COALESCE(catalog.proacl,acldefault('f',catalog.proowner))) a
   WHERE a.grantee=0 OR a.privilege_type<>'EXECUTE'
   OR (a.grantee<>catalog.proowner AND NOT EXISTS(SELECT FROM pg_roles allowed WHERE allowed.oid=a.grantee AND
      (allowed.rolname=contract.executor OR (contract.signature='platform.reserve_tenant_resource(uuid,uuid,uuid)' AND allowed.rolname='hich_security_owner_test')))
    AND NOT(contract.bind_function AND NOT a.is_grantable AND EXISTS(SELECT FROM pg_roles login JOIN provisioning_security.credential_jobs j
     ON login.rolname='hich_t_m_'||replace(j.company_id::text,'-','')||'_g'||j.generation
     WHERE login.oid=a.grantee AND j.purpose='MIGRATION' AND NOT login.rolsuper AND NOT login.rolcreaterole AND NOT login.rolcreatedb AND NOT login.rolreplication AND NOT login.rolbypassrls AND NOT login.rolinherit)))
   OR (a.grantee<>catalog.proowner AND a.is_grantable AND NOT(contract.bind_function AND pg_get_userbyid(a.grantee)='hich_security_owner_test')))
   OR (contract.executor IS NOT NULL AND NOT EXISTS(SELECT FROM aclexplode(COALESCE(catalog.proacl,acldefault('f',catalog.proowner))) a JOIN pg_roles grantee ON grantee.oid=a.grantee
     WHERE grantee.rolname=contract.executor AND a.privilege_type='EXECUTE' AND a.is_grantable=contract.bind_function AND a.grantor=catalog.proowner))
   OR (contract.signature='platform.reserve_tenant_resource(uuid,uuid,uuid)' AND NOT EXISTS(SELECT FROM aclexplode(catalog.proacl) a
     WHERE pg_get_userbyid(a.grantee)='hich_security_owner_test' AND a.privilege_type='EXECUTE' AND NOT a.is_grantable AND a.grantor=catalog.proowner))
  THEN RAISE EXCEPTION 'Native function ACL rejected: %',contract.signature;END IF;
  IF contract.language='plpgsql' THEN PERFORM pg_catalog.plpgsql_validator(catalog.oid);ELSE PERFORM pg_catalog.fmgr_sql_validator(catalog.oid);END IF;
 END LOOP;
 SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') INTO prepare FROM pg_proc WHERE oid='provisioning_security.prepare_tenant_attempt(uuid,uuid)'::regprocedure;
 SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') INTO reserve FROM pg_proc WHERE oid='platform.reserve_tenant_resource(uuid,uuid,uuid)'::regprocedure;
 SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') INTO inspect FROM pg_proc WHERE oid='provisioning_security.inspect_core_upgrade(uuid,uuid)'::regprocedure;
 state:=CASE WHEN prepare='9f57b8c16b8e54b41efce670eeb5ec1b1c3e9f59c2860b9c60dc7bba67fa8e93' AND reserve='24236c19153730a2b4e6d0bb1ee164eaf90bbc68336f9df2c1439ba8ca3b38f7' AND inspect='2e79fe13a1d60da05a8a49e5bb2db5cb0f95090e1ed9c0b4a60b31a27141c325' THEN 'installed21'
 WHEN prepare='f23a8275d7bd870187bcbefa89e19f6d6ac41ccb1dbe13fc9290dd64f7c42cb5' AND reserve='091c1f56d829b38ba98435c8b023b5b32dc84840415019b52e2d825e1da490fe' AND inspect='2e79fe13a1d60da05a8a49e5bb2db5cb0f95090e1ed9c0b4a60b31a27141c325' THEN 'installed22'
 WHEN prepare='f23a8275d7bd870187bcbefa89e19f6d6ac41ccb1dbe13fc9290dd64f7c42cb5' AND reserve='091c1f56d829b38ba98435c8b023b5b32dc84840415019b52e2d825e1da490fe' AND inspect='b0894f2008604d172026c061aa7f69092168f7cb38c5675b9956e9c25ca2cd1c' THEN 'installed23'
 WHEN prepare='f23a8275d7bd870187bcbefa89e19f6d6ac41ccb1dbe13fc9290dd64f7c42cb5' AND reserve='cfe9b4631f84ec62e2deac2339559c2cd3b6c20535af2f9fa08f4d40e1ad6bde' AND inspect='b0894f2008604d172026c061aa7f69092168f7cb38c5675b9956e9c25ca2cd1c' THEN 'stabilized' END;
 IF state IS NULL OR (current_setting('hich.phase08.required_state')='stabilized' AND state<>'stabilized') THEN RAISE EXCEPTION 'Split or unknown native checkpoint';END IF;
 IF NOT EXISTS(SELECT FROM pg_proc native_cleanup WHERE native_cleanup.oid='tenant_admission.test_cleanup_provisioning_company(uuid)'::regprocedure
 AND encode(sha256(convert_to(native_cleanup.prosrc,'UTF8')),'hex') IN ('047351d50390f5ad180cbc282784b08ef359132c621d0f08b9286cf8377928c7','81b2266b7fea40f623fd178c29e9ac9d13d686eef4810b831a5a9e5954a59031')
 AND pg_get_userbyid(native_cleanup.proowner)='hich_dev' AND native_cleanup.prosecdef AND native_cleanup.proconfig=ARRAY['search_path=pg_catalog, pg_temp']
 AND NOT EXISTS(SELECT FROM aclexplode(native_cleanup.proacl) a WHERE a.grantee<>native_cleanup.proowner AND
  (a.is_grantable OR a.privilege_type<>'EXECUTE' OR pg_get_userbyid(a.grantee)<>'hich_tenant_credential_test_control')))
 THEN RAISE EXCEPTION 'Native cleanup authority rejected';END IF;
 IF EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace CROSS JOIN LATERAL aclexplode(COALESCE(c.relacl,acldefault('r',c.relowner))) a
 WHERE n.nspname='platform' AND c.relname IN ('erp_core_feature_bindings','erp_core_readiness','erp_core_upgrade_jobs','erp_core_upgrade_receipts','erp_core_upgrade_audit') AND a.grantee<>c.relowner)
 THEN RAISE EXCEPTION 'Unexpected raw core table ACL';END IF;
 IF current_setting('hich.phase08.required_state')='stabilized' THEN
  IF NOT EXISTS(SELECT FROM pg_proc p WHERE p.oid=to_regprocedure('tenant_admission.test_erp_core_history_count(uuid,text)')
   AND encode(sha256(convert_to(p.prosrc,'UTF8')),'hex')='2925308ff70c8a08f0f3c897632616279d4e6aaff292bf5effdbfcddd9e780cd' AND pg_get_userbyid(p.proowner)='hich_dev'
   AND p.prosecdef AND p.provolatile='s' AND p.prokind='f' AND NOT p.proisstrict AND NOT p.proleakproof AND p.proparallel='u'
   AND p.pronargdefaults=0 AND p.prorettype='integer'::regtype AND NOT p.proretset AND p.proargnames=ARRAY['p_company','p_version']
   AND p.proconfig=ARRAY['search_path=pg_catalog, pg_temp'] AND (SELECT lanname FROM pg_language WHERE oid=p.prolang)='plpgsql'
   AND NOT EXISTS(SELECT FROM aclexplode(p.proacl) a WHERE a.grantee=0 OR a.privilege_type<>'EXECUTE' OR a.grantor<>p.proowner OR (a.grantee<>p.proowner AND (a.is_grantable OR pg_get_userbyid(a.grantee)<>'hich_tenant_credential_test_control')))
   AND EXISTS(SELECT FROM aclexplode(p.proacl) a WHERE pg_get_userbyid(a.grantee)='hich_tenant_credential_test_control' AND NOT a.is_grantable AND a.grantor=p.proowner AND a.privilege_type='EXECUTE'))
   OR (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='tenant_admission.test_cleanup_provisioning_company(uuid)'::regprocedure)<>'81b2266b7fea40f623fd178c29e9ac9d13d686eef4810b831a5a9e5954a59031'
  THEN RAISE EXCEPTION 'Additive TEST history/cleanup correction required';END IF;
 END IF;
 RAISE NOTICE 'PASS exact native checkpoint %, 33 function contracts and PostgreSQL validators',state;
END;$audit$;
SELECT CASE WHEN (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='platform.reserve_tenant_resource(uuid,uuid,uuid)'::regprocedure)='cfe9b4631f84ec62e2deac2339559c2cd3b6c20535af2f9fa08f4d40e1ad6bde' THEN 'stabilized' ELSE 'pending' END;
COMMIT;
