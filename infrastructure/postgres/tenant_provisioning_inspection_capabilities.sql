-- Fixed owner-only inspection shared by provisioning and paid-period credential renewal.
CREATE FUNCTION provisioning_security.inspect_owned_tenant_schema(p_company uuid,p_digest text) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET createrole_self_grant='' SET lock_timeout='1s' AS $$
DECLARE schema_name text;owner_role name;marker record;history record;
 invalid boolean:=false;history_exists boolean;v0 boolean:=false;v1 boolean:=false;v2 boolean:=false;hook_hash text;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 IF p_company IS NULL OR p_digest IS DISTINCT FROM 'befc2cfa91b5a051222e9ae279ce500291d8264440785d7ff4c6ec505f61d051' THEN RETURN 'QUARANTINED';END IF;
 schema_name:='tenant_'||replace(p_company::text,'-','');owner_role:=provisioning_security.tenant_role_name(p_company,'owner',1);
 IF NOT EXISTS(SELECT FROM pg_namespace WHERE nspname=schema_name AND pg_get_userbyid(nspowner)=owner_role)
 OR EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name AND
 (c.relkind NOT IN ('r','i') OR c.relrowsecurity OR c.relforcerowsecurity OR pg_get_userbyid(c.relowner)<>owner_role OR c.relname NOT IN ('_tenant_initialization','_tenant_initialization_pkey','flyway_schema_history','flyway_schema_history_pk','flyway_schema_history_s_idx','tenant_resource_manifest','tenant_resource_manifest_pkey')))
 OR EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=schema_name AND
 (p.proname<>'activate_tenant_resources' OR pg_get_userbyid(p.proowner)<>owner_role OR NOT p.prosecdef
 OR p.proargtypes<>'19 20 25 25'::oidvector OR p.proconfig IS DISTINCT FROM ARRAY['search_path=pg_catalog, pg_temp']))
 OR EXISTS(SELECT FROM pg_type t JOIN pg_namespace n ON n.oid=t.typnamespace WHERE n.nspname=schema_name AND
 (pg_get_userbyid(t.typowner)<>owner_role OR NOT (
 (t.typtype='c' AND EXISTS(SELECT FROM pg_class c WHERE c.reltype=t.oid AND c.relnamespace=n.oid AND c.relkind='r'))
 OR(t.typcategory='A' AND EXISTS(SELECT FROM pg_class c WHERE c.reltype=t.typelem AND c.relnamespace=n.oid AND c.relkind='r')))))
 OR EXISTS(SELECT FROM pg_inherits i JOIN pg_class c ON c.oid=i.inhrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name)
 OR EXISTS(SELECT FROM pg_attribute at JOIN pg_class c ON c.oid=at.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name AND c.relkind='r' AND at.attnum>0 AND NOT at.attisdropped AND at.atttypid NOT IN ('boolean'::regtype,'uuid'::regtype,'text'::regtype,'varchar'::regtype,'bpchar'::regtype,'int4'::regtype,'timestamp'::regtype,'timestamptz'::regtype))
 OR EXISTS(SELECT FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name AND NOT t.tgisinternal)
 OR EXISTS(SELECT FROM pg_roles WHERE rolname=owner_role AND (rolcanlogin OR rolsuper OR rolcreaterole OR rolcreatedb OR rolbypassrls))
 OR EXISTS(SELECT FROM pg_rewrite w JOIN pg_class c ON c.oid=w.ev_class JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name)
 OR EXISTS(SELECT FROM pg_roles r WHERE r.rolname=owner_role AND (r.rolinherit OR r.rolreplication))
 OR EXISTS(SELECT FROM pg_auth_members WHERE member=(SELECT oid FROM pg_roles WHERE rolname=owner_role))
 OR EXISTS(SELECT FROM pg_default_acl d CROSS JOIN LATERAL aclexplode(d.defaclacl) ac WHERE d.defaclrole=(SELECT oid FROM pg_roles WHERE rolname=owner_role) AND ac.grantee=0)
 OR EXISTS(SELECT FROM pg_proc f JOIN pg_namespace n ON n.oid=f.pronamespace
 CROSS JOIN LATERAL aclexplode(COALESCE(f.proacl,acldefault('f',f.proowner))) ac WHERE n.nspname=schema_name AND
 (f.prorettype<>'boolean'::regtype OR f.proretset OR f.prokind<>'f' OR ac.privilege_type<>'EXECUTE'
 OR ac.grantee NOT IN (f.proowner,(SELECT oid FROM pg_roles WHERE rolname=current_user)) OR (ac.is_grantable AND ac.grantee<>f.proowner)))
 OR EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
 CROSS JOIN LATERAL aclexplode(COALESCE(c.relacl,acldefault('r',c.relowner))) ac
 WHERE n.nspname=schema_name AND c.relkind='r' AND ac.grantee<>c.relowner AND NOT (
 c.relname='tenant_resource_manifest' AND ac.privilege_type='SELECT' AND NOT ac.is_grantable AND EXISTS(
 SELECT FROM provisioning_security.credential_jobs j JOIN pg_roles r ON r.rolname=provisioning_security.tenant_role_name(j.company_id,'runtime',j.generation)
 WHERE j.company_id=p_company AND j.purpose='RUNTIME' AND j.state IN ('ACTIVE','DRAINING','REVOKING') AND r.oid=ac.grantee)))

 OR EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name AND c.relkind='r'
 AND (SELECT count(*) FROM pg_attribute x WHERE x.attrelid=c.oid AND x.attnum>0 AND NOT x.attisdropped)<>CASE c.relname WHEN 'flyway_schema_history' THEN 10 ELSE 4 END)
 OR EXISTS(SELECT FROM pg_attribute x JOIN pg_class c ON c.oid=x.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace
 LEFT JOIN pg_attrdef d ON d.adrelid=c.oid AND d.adnum=x.attnum
 LEFT JOIN (VALUES ('_tenant_initialization','singleton',1,16,-1,true,NULL),
 ('_tenant_initialization','company_id',2,2950,-1,true,NULL),
 ('_tenant_initialization','foundation_job',3,2950,-1,true,NULL),
 ('_tenant_initialization','manifest_digest',4,25,-1,true,NULL),
 ('flyway_schema_history','installed_rank',1,23,-1,true,NULL),
 ('flyway_schema_history','version',2,1043,54,false,NULL),
 ('flyway_schema_history','description',3,1043,204,true,NULL),
 ('flyway_schema_history','type',4,1043,24,true,NULL),
 ('flyway_schema_history','script',5,1043,1004,true,NULL),
 ('flyway_schema_history','checksum',6,23,-1,false,NULL),
 ('flyway_schema_history','installed_by',7,1043,104,true,NULL),
 ('flyway_schema_history','installed_on',8,1114,-1,true,'now()'),
 ('flyway_schema_history','execution_time',9,23,-1,true,NULL),
 ('flyway_schema_history','success',10,16,-1,true,NULL),
 ('tenant_resource_manifest','product_code',1,1043,68,true,NULL),
 ('tenant_resource_manifest','manifest_version',2,23,-1,true,NULL),
 ('tenant_resource_manifest','resource_digest',3,1042,68,true,NULL),
 ('tenant_resource_manifest','migrated_at',4,1184,-1,true,'clock_timestamp()')) expected(table_name,column_name,ordinal,type_oid,type_mod,not_null,default_expression)
 ON expected.table_name=c.relname AND expected.column_name=x.attname
 WHERE n.nspname=schema_name AND c.relkind='r' AND x.attnum>0 AND
 (x.attisdropped OR expected.column_name IS NULL OR x.attnum<>expected.ordinal OR x.atttypid<>expected.type_oid::oid
 OR x.atttypmod<>expected.type_mod OR x.attnotnull<>expected.not_null OR x.attidentity<>'' OR x.attgenerated<>''
 OR pg_get_expr(d.adbin,d.adrelid) IS DISTINCT FROM expected.default_expression))

 OR EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name AND c.relkind='r'
 AND (SELECT count(*) FROM pg_constraint k WHERE k.conrelid=c.oid)<>CASE c.relname WHEN '_tenant_initialization' THEN 2 WHEN 'flyway_schema_history' THEN 1 ELSE 3 END)
 OR EXISTS(SELECT FROM pg_constraint k JOIN pg_class c ON c.oid=k.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace
 LEFT JOIN (VALUES ('_tenant_initialization','_tenant_initialization_pkey','PRIMARY KEY (singleton)'),
 ('_tenant_initialization','_tenant_initialization_singleton_check','CHECK (singleton)'),
 ('flyway_schema_history','flyway_schema_history_pk','PRIMARY KEY (installed_rank)'),
 ('tenant_resource_manifest','tenant_resource_manifest_manifest_version_check','CHECK ((manifest_version > 0))'),
 ('tenant_resource_manifest','tenant_resource_manifest_pkey','PRIMARY KEY (product_code)'),
 ('tenant_resource_manifest','tenant_resource_manifest_resource_digest_check','CHECK ((resource_digest ~ ''^[0-9a-f]{64}$''::text))')) expected(table_name,constraint_name,definition) ON expected.table_name=c.relname AND expected.constraint_name=k.conname
 WHERE n.nspname=schema_name AND (expected.constraint_name IS NULL OR NOT k.convalidated OR k.condeferrable OR pg_get_constraintdef(k.oid)<>expected.definition))
 THEN invalid:=true;END IF;
 IF NOT invalid THEN
  EXECUTE format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT TRUE, SET TRUE',owner_role,current_user);
  BEGIN
   EXECUTE format('SELECT count(*)=1 AND bool_and(company_id=$1 AND foundation_job=$2 AND manifest_digest=$3) AS verified FROM %I._tenant_initialization',schema_name)
   INTO marker USING p_company,(SELECT foundation_job FROM platform.tenant_registry WHERE company_id=p_company),'7d80baded653c7e1a15fc58c252f73733fd74d81fadeb65de87a1551a94472fd';
   invalid:=marker.verified IS DISTINCT FROM true;
   history_exists:=to_regclass(format('%I.flyway_schema_history',schema_name)) IS NOT NULL;
   IF history_exists THEN
    FOR history IN EXECUTE format('SELECT * FROM %I.flyway_schema_history ORDER BY installed_rank',schema_name) LOOP
     IF NOT history.success OR history.installed_by<>owner_role THEN invalid:=true;
     ELSIF history.version='0' AND history.type='BASELINE' AND history.description='Verified tenant foundation' AND history.checksum IS NULL AND NOT v0 AND NOT v1 AND NOT v2 THEN v0:=true;
     ELSIF history.version='1' AND history.type='SQL' AND history.script='V1__tenant_resource_manifest.sql' AND history.checksum=-881314649 AND v0 AND NOT v1 AND NOT v2 THEN v1:=true;
     ELSIF history.version='2' AND history.type='SQL' AND history.script='V2__tenant_activation_contract.sql' AND history.checksum=114347527 AND v1 AND NOT v2 THEN v2:=true;
     ELSE invalid:=true;END IF;
    END LOOP;
    IF NOT v0 THEN invalid:=true;END IF;
   END IF;
   IF v2 THEN
    EXECUTE format('SELECT EXISTS(SELECT FROM %I.tenant_resource_manifest WHERE manifest_version<>2 OR resource_digest<>$1 OR product_code NOT IN (''mobile_shop'',''salon'') OR NOT(product_code=ANY($2))) AS invalid',schema_name) INTO marker USING p_digest,ARRAY(SELECT product_code FROM platform.tenant_product_resources WHERE company_id=p_company AND state IN ('READY','MIGRATED'));
    IF marker.invalid THEN invalid:=true;END IF;
    SELECT encode(sha256(convert_to(p.prosrc,'UTF8')),'hex') INTO hook_hash FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
    WHERE n.nspname=schema_name AND p.proname='activate_tenant_resources' AND p.proargtypes='19 20 25 25'::oidvector;
    IF hook_hash IS DISTINCT FROM '2749e4260c250377d815ad9e401201a1e84c7cc73d552408b6531ab6f269e14b' OR NOT EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name AND c.relname='tenant_resource_manifest' AND c.relkind='r') THEN invalid:=true;END IF;
   ELSIF EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=schema_name) THEN invalid:=true;END IF;
  EXCEPTION WHEN undefined_table OR undefined_column OR no_data_found THEN invalid:=true;
  END;
  EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',owner_role,current_user,current_user);
 END IF;
 IF invalid THEN RETURN 'QUARANTINED';END IF;
 RETURN CASE WHEN v2 THEN 'MIGRATED' ELSE 'RESUMABLE' END;
END;$$;

CREATE OR REPLACE FUNCTION provisioning_security.inspect_tenant_attempt(p_attempt uuid) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE a platform.tenant_provisioning_attempts%ROWTYPE;status text;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO STRICT a FROM platform.tenant_provisioning_attempts WHERE id=p_attempt FOR UPDATE NOWAIT;
 IF NOT EXISTS(SELECT FROM billing.provisioning_outbox WHERE id=a.event_id AND state='PROCESSING' AND lease_token=a.claim_token AND lease_until>clock_timestamp())
 OR NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||a.company_id,0)) THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Inspection assignment is stale';END IF;
 status:=provisioning_security.inspect_owned_tenant_schema(a.company_id,a.manifest_digest);
 IF status='QUARANTINED' THEN PERFORM platform.quarantine_tenant_attempt(a.id);RETURN status;END IF;
 IF status='MIGRATED' AND EXISTS(SELECT FROM provisioning_security.credential_jobs WHERE job_id=a.migration_job AND state='REVOKED')
 AND NOT EXISTS(SELECT FROM pg_stat_activity WHERE usesysid=(SELECT oid FROM pg_roles WHERE rolname=provisioning_security.tenant_role_name(a.company_id,'migration',a.generation))) THEN
 UPDATE platform.tenant_provisioning_attempts SET state='MIGRATED' WHERE id=a.id AND state IN ('CLAIMED','EXECUTING');
 UPDATE platform.tenant_product_resources SET state='MIGRATED' WHERE company_id=a.company_id AND product_code=a.product_code AND state='PROVISIONING';
 END IF;
 RETURN status;
END;$$;

CREATE OR REPLACE FUNCTION provisioning_security.finalize_runtime_renewal(p_job uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET createrole_self_grant='' SET lock_timeout='1s' AS $$
DECLARE renewal platform.tenant_runtime_renewals%ROWTYPE;resource record;r name;o name;until_time timestamptz;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO STRICT renewal FROM platform.tenant_runtime_renewals WHERE job_id=p_job;
 IF NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||renewal.company_id,0)) OR EXISTS(SELECT FROM platform.tenant_provisioning_attempts WHERE company_id=renewal.company_id AND state IN ('CLAIMED','EXECUTING','MIGRATED')) THEN RAISE EXCEPTION USING ERRCODE='55P03',MESSAGE='Tenant migration is active';END IF;
 PERFORM platform.lock_runtime_renewal_authority(p_job);
 SELECT max(sp.valid_until) INTO until_time FROM billing.subscription_periods sp JOIN platform.catalog_products p ON p.id=sp.product_id
 JOIN platform.tenant_product_resources pr ON pr.product_code=p.code AND pr.company_id=sp.company_id AND pr.state='READY'
 WHERE sp.company_id=renewal.company_id AND sp.state='ALLOCATED' AND p.availability='AVAILABLE' AND p.provisioning_supported;
 SELECT * INTO STRICT renewal FROM platform.tenant_runtime_renewals WHERE job_id=p_job FOR UPDATE NOWAIT;
 IF renewal.state<>'PENDING' OR renewal.deadline<clock_timestamp()+interval '20 seconds' OR until_time<=clock_timestamp()
 OR renewal.expires_at>until_time+interval '45 seconds'
 OR NOT EXISTS(SELECT FROM platform.tenant_registry WHERE company_id=renewal.company_id AND state='BASE_READY') THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Current runtime renewal authority rejected';END IF;
 IF provisioning_security.inspect_owned_tenant_schema(renewal.company_id,'befc2cfa91b5a051222e9ae279ce500291d8264440785d7ff4c6ec505f61d051')<>'MIGRATED' THEN
 UPDATE platform.tenant_registry SET state='QUARANTINED',failure_code='FOUNDATION_CHANGED' WHERE company_id=renewal.company_id AND state<>'QUARANTINED';
 UPDATE platform.tenant_product_resources SET state='QUARANTINED' WHERE company_id=renewal.company_id AND state<>'QUARANTINED';
 PERFORM provisioning_security.manage_tenant_credential(p_job,'DISABLE');
 UPDATE platform.tenant_runtime_renewals SET state='REVOKED' WHERE job_id=p_job;
 INSERT INTO platform.tenant_provisioning_audit(attempt_id,event_id,company_id,generation,manifest_digest,service_identity,action,correlation_id,job_kind) VALUES(p_job,NULL,renewal.company_id,renewal.generation,'befc2cfa91b5a051222e9ae279ce500291d8264440785d7ff4c6ec505f61d051',session_user,'QUARANTINE',p_job,'RUNTIME_RENEWAL');
 RETURN;END IF;
 UPDATE provisioning_security.credential_jobs SET activation_permitted=true WHERE job_id=p_job AND state='STAGED';
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Staged renewal credential missing';END IF;
 PERFORM provisioning_security.manage_tenant_credential(p_job,'ACTIVATE');
 r:=provisioning_security.tenant_role_name(renewal.company_id,'runtime',renewal.generation);o:=provisioning_security.tenant_role_name(renewal.company_id,'owner',renewal.generation);
 EXECUTE format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT TRUE, SET TRUE',o,current_user);
 FOR resource IN SELECT * FROM platform.tenant_product_resources WHERE company_id=renewal.company_id AND state='READY' ORDER BY product_code LOOP
  EXECUTE format('SELECT %I.activate_tenant_resources($1,$2,$3,$4)','tenant_'||replace(renewal.company_id::text,'-','')) USING r,renewal.generation,resource.product_code,resource.manifest_digest;
 END LOOP;
 EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',o,current_user,current_user);
 EXECUTE format('GRANT EXECUTE ON FUNCTION tenant_admission.authorize_tenant_operation(uuid) TO %I',r);
 UPDATE platform.tenant_runtime_renewals SET state='COMPLETED' WHERE job_id=p_job;
 INSERT INTO platform.tenant_provisioning_audit(attempt_id,event_id,company_id,generation,manifest_digest,service_identity,action,correlation_id,job_kind) VALUES(p_job,NULL,renewal.company_id,renewal.generation,'befc2cfa91b5a051222e9ae279ce500291d8264440785d7ff4c6ec505f61d051',session_user,'RENEW',p_job,'RUNTIME_RENEWAL');
END;$$;

CREATE OR REPLACE FUNCTION provisioning_security.attempt_jobs(p_event uuid,p_token uuid)
RETURNS TABLE(attempt_id uuid,job_id uuid,purpose text,state text)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE c uuid;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT s.company_id INTO STRICT c FROM billing.provisioning_outbox e JOIN billing.subscriptions s ON s.id=e.subscription_id
 WHERE e.id=p_event AND e.state='PROCESSING' AND e.lease_token=p_token AND e.lease_until>clock_timestamp();
 RETURN QUERY SELECT a.id,j.job_id,j.purpose,j.state FROM platform.tenant_provisioning_attempts a
 JOIN provisioning_security.credential_jobs j ON j.job_id IN (a.migration_job,a.runtime_job)
 WHERE a.company_id=c AND a.claim_token<>p_token AND (a.lease_until<=clock_timestamp() OR NOT EXISTS(SELECT FROM billing.provisioning_outbox e WHERE e.id=a.event_id AND e.state='PROCESSING' AND e.lease_token=a.claim_token AND e.lease_until>clock_timestamp())) AND a.state IN ('CLAIMED','EXECUTING','MIGRATED') ORDER BY a.generation,j.purpose;
END;$$;

CREATE OR REPLACE FUNCTION provisioning_security.maintenance_jobs()
RETURNS TABLE(job_id uuid,state text)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 RETURN QUERY SELECT j.job_id,j.state FROM provisioning_security.credential_jobs j
 WHERE (j.state IN ('DRAINING','REVOKING') AND EXISTS(SELECT FROM platform.tenant_provisioning_attempts a WHERE j.job_id IN (a.migration_job,a.runtime_job)))
 OR EXISTS(SELECT FROM platform.tenant_provisioning_attempts a WHERE j.job_id IN (a.migration_job,a.runtime_job) AND a.state IN ('REVIEW','QUARANTINED') AND j.state<>'REVOKED')
 OR EXISTS(SELECT FROM platform.tenant_provisioning_attempts a WHERE j.job_id IN (a.migration_job,a.runtime_job)
 AND (a.lease_until<=clock_timestamp() OR NOT EXISTS(SELECT FROM billing.provisioning_outbox e WHERE e.id=a.event_id AND e.state='PROCESSING' AND e.lease_token=a.claim_token AND e.lease_until>clock_timestamp())) AND a.state IN ('CLAIMED','EXECUTING','MIGRATED') AND j.state<>'REVOKED')
 OR EXISTS(SELECT FROM platform.tenant_runtime_renewals r WHERE r.job_id=j.job_id AND (r.state='PENDING' AND r.deadline<=clock_timestamp() OR j.state IN ('DRAINING','REVOKING')) AND j.state<>'REVOKED') LIMIT 25;
END;$$;

CREATE OR REPLACE FUNCTION provisioning_security.reap_tenant_workers() RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE expired_attempt record;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 FOR expired_attempt IN SELECT * FROM platform.tenant_provisioning_attempts WHERE (lease_until<=clock_timestamp() OR NOT EXISTS(SELECT FROM billing.provisioning_outbox e WHERE e.id=tenant_provisioning_attempts.event_id AND e.state='PROCESSING' AND e.lease_token=tenant_provisioning_attempts.claim_token AND e.lease_until>clock_timestamp())) AND state IN ('CLAIMED','EXECUTING','MIGRATED') ORDER BY lease_until LIMIT 25 LOOP
  PERFORM provisioning_security.confirm_fenced_attempt(expired_attempt.id);
 END LOOP;
 UPDATE platform.tenant_runtime_renewals r SET state='REVOKED' WHERE r.state='PENDING'
 AND EXISTS(SELECT FROM provisioning_security.credential_jobs j WHERE j.job_id=r.job_id AND j.state='REVOKED');
 DELETE FROM platform.tenant_budget_instance b WHERE EXISTS(SELECT FROM platform.tenant_workers w WHERE w.id=b.id
 AND NOT tenant_admission.backend_matches(w.backend_pid,w.backend_start,('hich_provisioner_'||CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END)::name)
 AND NOT EXISTS(SELECT FROM platform.tenant_provisioning_attempts a WHERE a.worker=w.id AND a.state IN ('CLAIMED','EXECUTING','MIGRATED')));
END;$$;

CREATE OR REPLACE FUNCTION provisioning_security.prepare_runtime_renewal() RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE candidate record;g bigint;job uuid:=gen_random_uuid();deadline timestamptz:=clock_timestamp()+interval '45 seconds';
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT k.company,max(sp.valid_until) until_time INTO candidate FROM platform.tenant_runtime_credentials k
 JOIN platform.auth_companies c ON c.id=k.company AND c.status='ACTIVE'
 JOIN platform.tenant_registry r ON r.company_id=k.company AND r.state='BASE_READY'
 JOIN billing.subscription_periods sp ON sp.company_id=k.company AND sp.state='ALLOCATED'
 JOIN platform.catalog_products p ON p.id=sp.product_id AND p.availability='AVAILABLE' AND p.provisioning_supported
 JOIN platform.tenant_product_resources pr ON pr.company_id=k.company AND pr.product_code=p.code AND pr.state='READY'
 WHERE k.state='ACTIVE' AND NOT EXISTS(SELECT FROM platform.tenant_provisioning_attempts active_attempt WHERE active_attempt.company_id=k.company AND active_attempt.state IN ('CLAIMED','EXECUTING','MIGRATED')) AND NOT EXISTS(SELECT FROM platform.tenant_runtime_renewals rr WHERE rr.company_id=k.company AND rr.state='PENDING')
 GROUP BY k.company,k.expires_at HAVING max(sp.valid_until)>greatest(k.expires_at,clock_timestamp()) ORDER BY k.company LIMIT 1;
 IF NOT FOUND THEN RETURN NULL;END IF;
 IF NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||candidate.company,0)) THEN RETURN NULL;END IF;
 SELECT COALESCE(max(generation),0)+1 INTO g FROM provisioning_security.credential_jobs WHERE company_id=candidate.company;
 INSERT INTO provisioning_security.credential_jobs(job_id,company_id,purpose,generation,deadline,expires_at)
 VALUES(job,candidate.company,'RUNTIME',g,deadline,candidate.until_time+interval '45 seconds');
 INSERT INTO platform.tenant_runtime_renewals VALUES(job,candidate.company,g,deadline,candidate.until_time+interval '45 seconds','PENDING');
 RETURN job;
END;$$;
