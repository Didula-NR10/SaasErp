-- Source-only approved prerequisites; administrator installation requires separate owner authorization.
-- No new grant option, database CREATE/TEMP, PUBLIC grant, runtime role control or persistent owner membership.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout='1s';
SET LOCAL statement_timeout='15s';
DO $$ BEGIN
 IF current_database() NOT IN ('hich_erp','hich_erp_test') OR current_user<>session_user
 OR session_user NOT IN ('hich_dev','postgres') OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user)
 OR to_regclass('platform.erp_core_schema_history') IS NULL THEN RAISE EXCEPTION 'Core installer prerequisites rejected';END IF;
 IF NOT EXISTS(SELECT FROM platform.erp_core_schema_history WHERE version='2' AND success AND script='V2__independent_core_upgrades.sql')
 THEN RAISE EXCEPTION 'Core control history not verified';END IF;
END;$$;
DO $install$ DECLARE entry record; actual text; definition text;
 suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN
 FOR entry IN SELECT * FROM (VALUES
 ('platform.guard_tenant_migration_history()','acc348db22d86c44dc3b8e74cdd10f4dcd96eea5408f69b649589c5e3240cc19','490d99a5ba55948c14622da0ace752af8218aa66586adfcf29d0b0d23e662d09',false,false,true,'hich_security_owner_'),
 ('provisioning_security.inspect_owned_tenant_schema(uuid,text)','861930112a1dca504f0392d71d968f04e3c21fbbe093c8b7aee1171997cc2112','556e35c3e9edba7957df88f75a179b9d4a893d057f1c38eeb201924e7cecc939',true,false,false,NULL),
 ('provisioning_security.activate_tenant_attempt(uuid)','c80c84f720ff6858d1147beec560b25d4a0cbc84e9a330c52428d39bf04387e2','9ac7d01d2b41cd68aa287f154006d648cf497ac7db503475bc08bf22e7420371',true,false,false,'hich_migrator_'),
 ('provisioning_security.finalize_runtime_renewal(uuid)','79913c8526085c223aacbe41c03a5460f16764f7a874f9126131d65b9349078f','b0c76ae8cf7c924d06b48c561d02652ea57a10566b733e3e6ee3690be0058ba0',true,false,false,'hich_issuer_'),
 ('tenant_admission.bind_provisioning_step(uuid)','d417472ec32afe6aad9a9808dc4a96ae150a78375b340920bd29e5e8c604e334','c19b16dfe52c494d9d210137d41e1e2e9451e52ceee7573cf9d2b04ce90e605b',false,true,false,'hich_security_owner_'),
 ('platform.enforce_tenant_migration_session()','874aa8d4dc53c25361703b0f4e587a63cb74d35f7208d111fef6b677e7bc7189','1220cbea239118de7e5125542f8be3064f429ed03f95296bedfd483304b029e8',false,false,false,'hich_security_owner_'),
 ('provisioning_security.prepare_tenant_attempt(uuid,uuid)','f23a8275d7bd870187bcbefa89e19f6d6ac41ccb1dbe13fc9290dd64f7c42cb5','9f57b8c16b8e54b41efce670eeb5ec1b1c3e9f59c2860b9c60dc7bba67fa8e93',true,false,false,'hich_issuer_'),
 ('billing.claim_tenant_work(uuid)','615c94e948ac0aceb3f8bc04092a1f4814738c1bf92a99e1933a0683a3868cf9','fecbcae1c7a73f658fc4c2f456eef15272dab2a3de5b2ce91b3a60c9d39e8e03',false,false,false,'hich_provisioner_')) approved(signature,predecessor,successor,security_owner,bind_function,plain_config,executor_prefix) LOOP
 SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') INTO actual FROM pg_proc WHERE oid=to_regprocedure(entry.signature);
 IF NOT EXISTS(SELECT FROM pg_proc p JOIN pg_roles r ON r.oid=p.proowner WHERE p.oid=to_regprocedure(entry.signature)
 AND r.rolname=(CASE WHEN entry.security_owner THEN 'hich_security_owner_' ELSE 'hich_migrator_' END)||suffix
 AND p.prosecdef AND p.proconfig=CASE WHEN entry.security_owner THEN ARRAY['search_path=pg_catalog, pg_temp','createrole_self_grant=','lock_timeout=1s']
 WHEN entry.plain_config THEN ARRAY['search_path=pg_catalog, pg_temp'] ELSE ARRAY['search_path=pg_catalog, pg_temp','lock_timeout=1s'] END
 AND NOT r.rolsuper AND r.rolcreaterole=entry.security_owner AND NOT r.rolcreatedb AND NOT r.rolbypassrls
 AND NOT r.rolinherit AND NOT r.rolreplication AND r.rolcanlogin=NOT entry.security_owner)
 THEN RAISE EXCEPTION 'Core predecessor owner/configuration rejected: %',entry.signature;END IF;
 IF EXISTS(SELECT FROM pg_proc p CROSS JOIN LATERAL aclexplode(COALESCE(p.proacl,acldefault('f',p.proowner))) a
 WHERE p.oid=to_regprocedure(entry.signature) AND (a.grantee=0 OR a.privilege_type<>'EXECUTE'
 OR (a.is_grantable AND a.grantee<>p.proowner AND NOT(entry.bind_function AND a.grantee=(SELECT oid FROM pg_roles WHERE rolname='hich_security_owner_'||suffix)))
 OR (a.grantee<>p.proowner AND NOT EXISTS(SELECT FROM pg_roles expected WHERE expected.rolname=entry.executor_prefix||suffix AND expected.oid=a.grantee)
 AND NOT(entry.bind_function AND NOT a.is_grantable AND EXISTS(SELECT FROM pg_roles r JOIN provisioning_security.credential_jobs j
 ON r.rolname='hich_'||CASE suffix WHEN 'dev' THEN 'd' ELSE 't' END||'_m_'||replace(j.company_id::text,'-','')||'_g'||j.generation
 WHERE r.oid=a.grantee AND j.purpose='MIGRATION' AND NOT r.rolsuper AND NOT r.rolcreaterole AND NOT r.rolcreatedb AND NOT r.rolreplication AND NOT r.rolbypassrls)))))
 OR (entry.executor_prefix IS NOT NULL AND NOT EXISTS(SELECT FROM pg_proc p
 CROSS JOIN LATERAL aclexplode(COALESCE(p.proacl,acldefault('f',p.proowner))) a
 JOIN pg_roles expected ON expected.oid=a.grantee AND expected.rolname=entry.executor_prefix||suffix
 WHERE p.oid=to_regprocedure(entry.signature) AND a.privilege_type='EXECUTE' AND a.is_grantable=entry.bind_function))
 THEN RAISE EXCEPTION 'Core predecessor ACL rejected: %',entry.signature;END IF;
 IF actual=entry.successor THEN CONTINUE;END IF;
 IF actual IS DISTINCT FROM entry.predecessor THEN RAISE EXCEPTION 'Core predecessor definition changed: %',entry.signature;END IF;
 definition:=pg_get_functiondef(to_regprocedure(entry.signature));
 CASE entry.signature
 WHEN 'platform.guard_tenant_migration_history()' THEN
 definition:=replace(definition,$old$OR (NEW.version='2' AND NEW.type='SQL' AND NEW.script='V2__tenant_activation_contract.sql' AND NEW.checksum=114347527))$old$,$new$OR (NEW.version='2' AND NEW.type='SQL' AND NEW.script='V2__tenant_activation_contract.sql' AND NEW.checksum=114347527)
 OR (NEW.version='3' AND NEW.type='SQL' AND NEW.script='V3__erp_core_readiness.sql' AND NEW.checksum=-1636187240))$new$);
 WHEN 'provisioning_security.inspect_owned_tenant_schema(uuid,text)' THEN
 definition:=replace(definition,$old$v2 boolean:=false;hook_hash text;$old$,$new$v2 boolean:=false;v3 boolean:=false;core_ready boolean:=false;hook_hash text;$new$);
 definition:=replace(definition,$old$'tenant_resource_manifest_pkey')))$old$,$new$'tenant_resource_manifest_pkey','erp_core_readiness','erp_core_readiness_pkey')))$new$);
 definition:=replace(definition,$old$c.relname='tenant_resource_manifest' AND ac.privilege_type='SELECT'$old$,$new$c.relname IN ('tenant_resource_manifest','erp_core_readiness') AND ac.privilege_type='SELECT'$new$);
 definition:=replace(definition,$old$('tenant_resource_manifest','product_code',1,1043,68,true,NULL),$old$,$new$('erp_core_readiness','singleton',1,16,-1,true,NULL),
 ('erp_core_readiness','manifest_version',2,23,-1,true,NULL),
 ('erp_core_readiness','resource_digest',3,1042,68,true,NULL),
 ('erp_core_readiness','migrated_at',4,1184,-1,true,'clock_timestamp()'),
 ('tenant_resource_manifest','product_code',1,1043,68,true,NULL),$new$);
 definition:=replace(definition,$old$WHEN 'flyway_schema_history' THEN 1 ELSE 3 END)$old$,$new$WHEN 'flyway_schema_history' THEN 1 WHEN 'erp_core_readiness' THEN 4 ELSE 3 END)$new$);
 definition:=replace(definition,$old$('tenant_resource_manifest','tenant_resource_manifest_manifest_version_check'$old$,$new$('erp_core_readiness','erp_core_readiness_pkey','PRIMARY KEY (singleton)'),
 ('erp_core_readiness','erp_core_readiness_singleton_check','CHECK (singleton)'),
 ('erp_core_readiness','erp_core_readiness_manifest_version_check','CHECK ((manifest_version = 1))'),
 ('erp_core_readiness','erp_core_readiness_resource_digest_check','CHECK ((resource_digest ~ ''^[0-9a-f]{64}$''::text))'),
 ('tenant_resource_manifest','tenant_resource_manifest_manifest_version_check'$new$);
 definition:=replace(definition,$old$     ELSE invalid:=true;END IF;
    END LOOP;$old$,$new$     ELSIF history.version='3' AND history.type='SQL' AND history.script='V3__erp_core_readiness.sql' AND history.checksum=-1636187240 AND v2 AND NOT v3 THEN v3:=true;
     ELSE invalid:=true;END IF;
    END LOOP;$new$);
 definition:=replace(definition,$old$   IF v2 THEN
$old$,$new$   IF v3 IS DISTINCT FROM (to_regclass(format('%I.erp_core_readiness',schema_name)) IS NOT NULL) THEN invalid:=true;END IF;
   IF v3 THEN
    EXECUTE format('SELECT count(*)=1 AND bool_and(singleton AND manifest_version=1 AND resource_digest=$1) AS verified FROM %I.erp_core_readiness',schema_name) INTO marker USING '03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326';
    core_ready:=marker.verified IS TRUE;
    EXECUTE format('SELECT EXISTS(SELECT FROM %I.erp_core_readiness WHERE NOT singleton OR manifest_version<>1 OR resource_digest<>$1) AS invalid',schema_name) INTO marker USING '03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326';
    IF marker.invalid THEN invalid:=true;END IF;
   END IF;
   IF v2 THEN
$new$);
 definition:=replace(definition,$old$ RETURN CASE WHEN v2 THEN 'MIGRATED' ELSE 'RESUMABLE' END;$old$,$new$ PERFORM platform.attest_erp_core_readiness(p_company,core_ready);
 RETURN CASE WHEN v3 AND NOT core_ready THEN 'RESUMABLE' WHEN v2 THEN 'MIGRATED' ELSE 'RESUMABLE' END;$new$);
 WHEN 'provisioning_security.activate_tenant_attempt(uuid)' THEN
 definition:=replace(definition,$old$ EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',o,current_user,current_user);$old$,$new$ IF platform.grant_erp_core_runtime(a.company_id) THEN
  EXECUTE format('GRANT SELECT ON %I.erp_core_readiness TO %I',schema_name,r);
 END IF;
 EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',o,current_user,current_user);$new$);
 WHEN 'provisioning_security.finalize_runtime_renewal(uuid)' THEN
 definition:=replace(definition,$old$ EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',o,current_user,current_user);$old$,$new$ IF platform.grant_erp_core_runtime(renewal.company_id) THEN
  EXECUTE format('GRANT SELECT ON %I.erp_core_readiness TO %I','tenant_'||replace(renewal.company_id::text,'-',''),r);
 END IF;
 EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',o,current_user,current_user);$new$);
 WHEN 'tenant_admission.bind_provisioning_step(uuid)' THEN
 definition:=replace(definition,$old$BEGIN
$old$,$new$BEGIN
 IF EXISTS(SELECT FROM platform.erp_core_upgrade_jobs WHERE id=p_attempt) THEN RETURN platform.bind_erp_core_upgrade(p_attempt);END IF;
$new$);
 WHEN 'platform.enforce_tenant_migration_session()' THEN
 definition:=replace(definition,$old$ -- Accepted pre-registry isolation fixtures retain their existing authority.$old$,$new$ IF EXISTS(SELECT FROM platform.erp_core_upgrade_jobs j WHERE j.company_id=company AND j.state='EXECUTING'
 AND session_user='hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' ELSE 't' END||'_m_'||replace(company::text,'-','')||'_g'||j.generation) THEN
  PERFORM platform.enforce_erp_core_migration();RETURN;END IF;
 -- Accepted pre-registry isolation fixtures retain their existing authority.$new$);
 WHEN 'provisioning_security.prepare_tenant_attempt(uuid,uuid)' THEN
 definition:=replace(definition,$old$ IF FOUND THEN RETURN NEXT a;RETURN;END IF;$old$,$new$ IF FOUND THEN RETURN NEXT a;RETURN;END IF;
 IF EXISTS(SELECT FROM platform.erp_core_upgrade_jobs WHERE company_id=c AND state NOT IN ('COMPLETED','QUARANTINED')) THEN RAISE EXCEPTION 'Independent core upgrade is pending';END IF;$new$);
 WHEN 'billing.claim_tenant_work(uuid)' THEN
 definition:=replace(definition,$old$  IF EXISTS(SELECT FROM billing.provisioning_outbox oe$old$,$new$  IF EXISTS(SELECT FROM platform.erp_core_upgrade_jobs WHERE company_id=candidate.company_id AND state NOT IN ('COMPLETED','QUARANTINED')) THEN CONTINUE;END IF;
  IF EXISTS(SELECT FROM billing.provisioning_outbox oe$new$);
 ELSE RAISE EXCEPTION 'Unapproved core installer target';END CASE;
 EXECUTE definition;
 IF (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid=to_regprocedure(entry.signature))
 IS DISTINCT FROM entry.successor THEN RAISE EXCEPTION 'Core installed definition rejected';END IF;
 END LOOP;
END;$install$;
DO $helpers$ DECLARE helper record; BEGIN
 FOR helper IN SELECT * FROM (VALUES
 ('provisioning_security.prepare_core_upgrade(uuid,uuid)','e81edb882937246e5795d0f4c8130cab64f3bbbd1392ef1a6844385f4c130258'),
 ('provisioning_security.configure_core_upgrade(uuid,uuid)','ac1524253965b725ffd41ee4d7eb8c7de9690f95b4f6df85fde94ca359619397'),
 ('provisioning_security.inspect_core_upgrade(uuid,uuid)','2e79fe13a1d60da05a8a49e5bb2db5cb0f95090e1ed9c0b4a60b31a27141c325'),
 ('provisioning_security.finish_core_upgrade(uuid,uuid,text)','634829c1ddccd33e1f51475c6444ccc537b1eac1da5d15e3e96c5b9d2fc666fe')) approved(signature,digest) LOOP
 IF to_regprocedure(helper.signature) IS NOT NULL AND NOT EXISTS(SELECT FROM pg_proc p WHERE p.oid=to_regprocedure(helper.signature)
 AND encode(sha256(convert_to(p.prosrc,'UTF8')),'hex')=helper.digest
 AND pg_get_userbyid(p.proowner)='hich_security_owner_'||CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END
 AND p.prosecdef AND p.proconfig=ARRAY['search_path=pg_catalog, pg_temp','createrole_self_grant=','lock_timeout=1s']
 AND NOT EXISTS(SELECT FROM aclexplode(COALESCE(p.proacl,acldefault('f',p.proowner))) a WHERE a.grantee=0 OR a.privilege_type<>'EXECUTE' OR (a.grantee<>p.proowner AND (a.is_grantable OR a.grantee<>(SELECT oid FROM pg_roles WHERE rolname='hich_issuer_'||CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END)))))
 THEN RAISE EXCEPTION 'Existing core helper differs';END IF;
 END LOOP;
END;$helpers$;
\ir erp_core_upgrade_capabilities.sql
DO $grants$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;signature text; BEGIN
 IF has_schema_privilege('hich_security_owner_'||suffix,'provisioning_security','CREATE') THEN RAISE EXCEPTION 'Unexpected pre-existing core schema CREATE';END IF;
 -- Temporary CREATE is required only to transfer function ownership; revoked before transaction commits.
 EXECUTE format('GRANT CREATE ON SCHEMA provisioning_security TO %I','hich_security_owner_'||suffix);
 FOREACH signature IN ARRAY ARRAY['provisioning_security.prepare_core_upgrade(uuid,uuid)','provisioning_security.configure_core_upgrade(uuid,uuid)','provisioning_security.inspect_core_upgrade(uuid,uuid)','provisioning_security.finish_core_upgrade(uuid,uuid,text)'] LOOP
  EXECUTE format('ALTER FUNCTION %s OWNER TO %I',signature,'hich_security_owner_'||suffix);
  EXECUTE format('REVOKE ALL ON FUNCTION %s FROM PUBLIC,hich_runtime',signature);
  EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO %I',signature,'hich_issuer_'||suffix);
 END LOOP;
 EXECUTE format('REVOKE CREATE ON SCHEMA provisioning_security FROM %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.lock_erp_core_upgrade(uuid,uuid),platform.prepare_erp_core_upgrade(uuid,uuid,uuid,bigint),platform.erp_core_upgrade_ready(uuid,uuid),platform.finish_erp_core_upgrade(uuid,uuid,text),platform.grant_erp_core_runtime(uuid),platform.attest_erp_core_readiness(uuid,boolean),platform.quarantine_erp_core_integrity(uuid,uuid) TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.erp_core_attempt_ready(uuid),platform.invalidate_erp_core_attempt(uuid),platform.erp_core_upgrade_receipt(uuid,uuid),platform.start_erp_core_upgrade(uuid,uuid,integer),platform.reserve_erp_core_nonce(uuid,text) TO %I','hich_issuer_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.claim_erp_core_upgrade(uuid) TO %I','hich_provisioner_'||suffix);
 IF has_schema_privilege('hich_security_owner_'||suffix,'provisioning_security','CREATE') THEN RAISE EXCEPTION 'Temporary core schema CREATE remains';END IF;
 IF EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
 CROSS JOIN LATERAL aclexplode(COALESCE(p.proacl,acldefault('f',p.proowner))) a
 WHERE n.nspname='provisioning_security' AND p.proname IN ('prepare_core_upgrade','configure_core_upgrade','inspect_core_upgrade','finish_core_upgrade')
 AND (pg_get_userbyid(p.proowner)<>'hich_security_owner_'||suffix OR NOT p.prosecdef
 OR p.proconfig IS DISTINCT FROM ARRAY['search_path=pg_catalog, pg_temp','createrole_self_grant=','lock_timeout=1s']
 OR a.grantee=0 OR a.privilege_type<>'EXECUTE' OR (a.grantee<>p.proowner AND (a.is_grantable OR a.grantee<>(SELECT oid FROM pg_roles WHERE rolname='hich_issuer_'||suffix)))))
 THEN RAISE EXCEPTION 'Core helper postflight authority rejected';END IF;
END;$grants$;
COMMIT;
