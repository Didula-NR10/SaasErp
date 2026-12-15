-- Administrator-installed fixed capabilities; issuer receives EXECUTE, never raw role control.
CREATE FUNCTION provisioning_security.prepare_tenant_attempt(p_event uuid,p_token uuid)
RETURNS SETOF platform.tenant_provisioning_attempts
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET createrole_self_grant='' SET lock_timeout='1s' AS $$
DECLARE plan record;c uuid;product text;worker_id uuid;g bigint;a platform.tenant_provisioning_attempts%ROWTYPE;deadline timestamptz;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT s.company_id,p.code,e.lease_until INTO STRICT c,product,deadline FROM billing.provisioning_outbox e
 JOIN billing.subscriptions s ON s.id=e.subscription_id JOIN platform.catalog_products p ON p.id=s.product_id
 WHERE e.id=p_event AND e.state='PROCESSING' AND e.lease_token=p_token;
 PERFORM billing.lock_tenant_activation_authority(p_event,p_token);
 IF NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||c,0)) THEN
  RAISE EXCEPTION USING ERRCODE='55P03',MESSAGE='Tenant execution busy';END IF;
 SELECT w.id INTO STRICT worker_id FROM platform.tenant_work_claims cl JOIN platform.tenant_workers w ON w.id=cl.worker
 JOIN pg_stat_activity b ON b.pid=w.backend_pid AND b.backend_start=w.backend_start
 WHERE cl.event_id=p_event AND cl.claim_token=p_token AND b.usename='hich_provisioner_'||CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
 SELECT * INTO a FROM platform.tenant_provisioning_attempts WHERE event_id=p_event AND claim_token=p_token;
 IF FOUND THEN RETURN NEXT a;RETURN;END IF;
 IF EXISTS(SELECT FROM platform.tenant_provisioning_attempts WHERE company_id=c AND state IN ('CLAIMED','EXECUTING','MIGRATED')) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Previous executor must be fenced';END IF;
 SELECT * INTO plan FROM platform.reserve_tenant_resource(p_event,p_token,gen_random_uuid());
 IF plan.foundation_state='RESERVED' THEN
  IF provisioning_security.initialize_tenant_foundation(p_event,p_token,gen_random_uuid())<>'BASE_READY' THEN
   RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Tenant foundation rejected';END IF;
 ELSIF plan.foundation_state<>'BASE_READY' THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Tenant foundation unavailable';END IF;
 IF deadline<clock_timestamp()+interval '20 seconds' OR NOT billing.provisioning_eligibility(p_event,p_token) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Preparation eligibility rejected';END IF;
 SELECT greatest(COALESCE((SELECT max(generation) FROM platform.tenant_provisioning_attempts WHERE company_id=c),0),
 COALESCE((SELECT max(generation) FROM provisioning_security.credential_jobs WHERE company_id=c),0))+1 INTO g;
 INSERT INTO platform.tenant_provisioning_attempts(event_id,claim_token,company_id,product_code,generation,worker,state,lease_until,manifest_digest)
 SELECT p_event,p_token,c,product,g,worker_id,'CLAIMED',deadline,m.digest FROM platform.tenant_migration_manifests m WHERE m.product_code=product AND m.version=2 RETURNING * INTO a;
 IF a.id IS NULL THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Approved migration manifest missing';END IF;
 INSERT INTO provisioning_security.credential_jobs(job_id,company_id,purpose,generation,deadline,expires_at,activation_permitted)
 VALUES(a.migration_job,c,'MIGRATION',g,deadline,deadline,true),
 (a.runtime_job,c,'RUNTIME',g,deadline,deadline+interval '720 hours',false);
 UPDATE platform.tenant_product_resources SET state='PROVISIONING',manifest_version=2,manifest_digest=a.manifest_digest
 WHERE company_id=c AND product_code=product AND state='NOT_PROVISIONED';
 UPDATE platform.tenant_product_resources SET state='PROVISIONING' WHERE company_id=c AND product_code=product AND state='RETRY_WAIT';
 INSERT INTO platform.tenant_provisioning_audit(attempt_id,event_id,company_id,generation,manifest_digest,service_identity,action,correlation_id)
 VALUES(a.id,p_event,c,g,a.manifest_digest,session_user,'PREPARE',a.correlation_id);
 RETURN NEXT a;
END;$$;
CREATE FUNCTION provisioning_security.attempt_jobs(p_event uuid,p_token uuid)
RETURNS TABLE(attempt_id uuid,job_id uuid,purpose text,state text)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE c uuid;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT s.company_id INTO STRICT c FROM billing.provisioning_outbox e JOIN billing.subscriptions s ON s.id=e.subscription_id
 WHERE e.id=p_event AND e.state='PROCESSING' AND e.lease_token=p_token AND e.lease_until>clock_timestamp();
 RETURN QUERY SELECT a.id,j.job_id,j.purpose,j.state FROM platform.tenant_provisioning_attempts a
 JOIN provisioning_security.credential_jobs j ON j.job_id IN (a.migration_job,a.runtime_job)
 WHERE a.company_id=c AND a.claim_token<>p_token AND a.lease_until<=clock_timestamp() AND a.state IN ('CLAIMED','EXECUTING','MIGRATED') ORDER BY a.generation,j.purpose;
END;$$;
CREATE FUNCTION provisioning_security.close_unstaged_job(p_job uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE j provisioning_security.credential_jobs%ROWTYPE;r name;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO STRICT j FROM provisioning_security.credential_jobs WHERE job_id=p_job FOR UPDATE NOWAIT;
 IF j.state<>'APPROVED' OR NOT (EXISTS(SELECT FROM platform.tenant_provisioning_attempts WHERE p_job IN (migration_job,runtime_job)) OR EXISTS(SELECT FROM platform.tenant_runtime_renewals WHERE job_id=p_job)) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unstaged assignment rejected';END IF;
 r:=provisioning_security.tenant_role_name(j.company_id,lower(j.purpose),j.generation);
 IF EXISTS(SELECT FROM pg_roles WHERE rolname=r AND rolcanlogin)
 OR EXISTS(SELECT FROM pg_stat_activity WHERE usesysid=(SELECT oid FROM pg_roles WHERE rolname=r)) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Unstaged role is not quiescent';END IF;
 UPDATE provisioning_security.credential_jobs SET state='REVOKED' WHERE job_id=p_job;
END;$$;
CREATE FUNCTION provisioning_security.confirm_fenced_attempt(p_attempt uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE a platform.tenant_provisioning_attempts%ROWTYPE;j record;r name;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO STRICT a FROM platform.tenant_provisioning_attempts WHERE id=p_attempt FOR UPDATE NOWAIT;
 IF a.state='FENCED' THEN RETURN true;END IF;
 IF a.state NOT IN ('CLAIMED','EXECUTING','MIGRATED') OR EXISTS(SELECT FROM billing.provisioning_outbox WHERE id=a.event_id
 AND state='PROCESSING' AND lease_token=a.claim_token AND lease_until>clock_timestamp()) THEN RETURN false;END IF;
 FOR j IN SELECT * FROM provisioning_security.credential_jobs WHERE job_id IN (a.migration_job,a.runtime_job) LOOP
  r:=provisioning_security.tenant_role_name(j.company_id,lower(j.purpose),j.generation);
  IF j.state<>'REVOKED' OR EXISTS(SELECT FROM pg_roles WHERE rolname=r AND rolcanlogin)
   OR EXISTS(SELECT FROM pg_stat_activity WHERE usesysid=(SELECT oid FROM pg_roles WHERE rolname=r)) THEN RETURN false;END IF;
 END LOOP;
 UPDATE platform.tenant_provisioning_attempts SET state='FENCED' WHERE id=a.id;
 INSERT INTO platform.tenant_provisioning_audit(attempt_id,event_id,company_id,generation,manifest_digest,service_identity,action,correlation_id)
 VALUES(a.id,a.event_id,a.company_id,a.generation,a.manifest_digest,session_user,'FENCE',a.correlation_id);
 RETURN true;
END;$$;
CREATE FUNCTION provisioning_security.inspect_tenant_attempt(p_attempt uuid) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET createrole_self_grant='' SET lock_timeout='1s' AS $$
DECLARE a platform.tenant_provisioning_attempts%ROWTYPE;schema_name text;owner_role name;marker record;history record;
 invalid boolean:=false;history_exists boolean;v0 boolean:=false;v1 boolean:=false;v2 boolean:=false;hook_hash text;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO STRICT a FROM platform.tenant_provisioning_attempts WHERE id=p_attempt FOR UPDATE NOWAIT;
 IF NOT EXISTS(SELECT FROM billing.provisioning_outbox WHERE id=a.event_id AND state='PROCESSING' AND lease_token=a.claim_token AND lease_until>clock_timestamp())
 OR NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||a.company_id,0)) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Inspection assignment is stale';END IF;
 schema_name:='tenant_'||replace(a.company_id::text,'-','');owner_role:=provisioning_security.tenant_role_name(a.company_id,'owner',a.generation);
 IF NOT EXISTS(SELECT FROM pg_namespace WHERE nspname=schema_name AND pg_get_userbyid(nspowner)=owner_role)
 OR EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name AND
 (c.relkind NOT IN ('r','i') OR pg_get_userbyid(c.relowner)<>owner_role OR c.relname NOT IN ('_tenant_initialization','_tenant_initialization_pkey','flyway_schema_history','flyway_schema_history_pk','flyway_schema_history_s_idx','tenant_resource_manifest','tenant_resource_manifest_pkey')))
 OR EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=schema_name AND
 (p.proname<>'activate_tenant_resources' OR pg_get_userbyid(p.proowner)<>owner_role OR NOT p.prosecdef
 OR p.proargtypes<>'19 20 25 25'::oidvector OR p.proconfig IS DISTINCT FROM ARRAY['search_path=pg_catalog, pg_temp']))
 OR EXISTS(SELECT FROM pg_type t JOIN pg_namespace n ON n.oid=t.typnamespace WHERE n.nspname=schema_name AND t.typname NOT IN ('_tenant_initialization','__tenant_initialization','flyway_schema_history','_flyway_schema_history','tenant_resource_manifest','_tenant_resource_manifest'))
 OR EXISTS(SELECT FROM pg_inherits i JOIN pg_class c ON c.oid=i.inhrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name)
 OR EXISTS(SELECT FROM pg_attribute at JOIN pg_class c ON c.oid=at.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name AND c.relkind='r' AND at.attnum>0 AND NOT at.attisdropped AND at.atttypid NOT IN ('boolean'::regtype,'uuid'::regtype,'text'::regtype,'varchar'::regtype,'bpchar'::regtype,'int4'::regtype,'timestamptz'::regtype))
 OR EXISTS(SELECT FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name AND NOT t.tgisinternal)
 OR EXISTS(SELECT FROM pg_roles WHERE rolname=owner_role AND (rolcanlogin OR rolsuper OR rolcreaterole OR rolcreatedb OR rolbypassrls)) THEN invalid:=true;END IF;
 IF NOT invalid THEN
  EXECUTE format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT TRUE, SET TRUE',owner_role,current_user);
  BEGIN
   EXECUTE format('SELECT count(*)=1 AND bool_and(company_id=$1 AND foundation_job=$2 AND manifest_digest=$3) AS verified FROM %I._tenant_initialization',schema_name)
   INTO marker USING a.company_id,(SELECT foundation_job FROM platform.tenant_registry WHERE company_id=a.company_id),'7d80baded653c7e1a15fc58c252f73733fd74d81fadeb65de87a1551a94472fd';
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
    SELECT encode(sha256(convert_to(p.prosrc,'UTF8')),'hex') INTO hook_hash FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
    WHERE n.nspname=schema_name AND p.proname='activate_tenant_resources' AND p.proargtypes='19 20 25 25'::oidvector;
    IF hook_hash IS DISTINCT FROM '2749e4260c250377d815ad9e401201a1e84c7cc73d552408b6531ab6f269e14b' OR NOT EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name AND c.relname='tenant_resource_manifest' AND c.relkind='r') THEN invalid:=true;END IF;
   ELSIF EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=schema_name) THEN invalid:=true;END IF;
  EXCEPTION WHEN undefined_table OR undefined_column OR no_data_found THEN invalid:=true;
  END;
  EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',owner_role,current_user,current_user);
 END IF;
 IF invalid THEN PERFORM platform.quarantine_tenant_attempt(a.id);RETURN 'QUARANTINED';END IF;
 IF v2 THEN
  -- Readiness requires quiescence, not just successfully committed history.
  IF EXISTS(SELECT FROM provisioning_security.credential_jobs WHERE job_id=a.migration_job AND state='REVOKED')
  AND NOT EXISTS(SELECT FROM pg_stat_activity WHERE usesysid=(SELECT oid FROM pg_roles WHERE rolname=provisioning_security.tenant_role_name(a.company_id,'migration',a.generation))) THEN
   UPDATE platform.tenant_provisioning_attempts SET state='MIGRATED' WHERE id=a.id AND state IN ('CLAIMED','EXECUTING');
   UPDATE platform.tenant_product_resources SET state='MIGRATED' WHERE company_id=a.company_id AND product_code=a.product_code AND state='PROVISIONING';
  END IF;
  RETURN 'MIGRATED';
 END IF;
 RETURN 'RESUMABLE';
END;$$;
CREATE FUNCTION provisioning_security.configure_migration_step(p_attempt uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE a platform.tenant_provisioning_attempts%ROWTYPE;r name;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO STRICT a FROM platform.tenant_provisioning_attempts WHERE id=p_attempt FOR UPDATE NOWAIT;
 IF a.lease_until<clock_timestamp()+interval '20 seconds' OR a.state NOT IN ('CLAIMED','EXECUTING')
 OR NOT EXISTS(SELECT FROM billing.provisioning_outbox WHERE id=a.event_id AND lease_token=a.claim_token AND state='PROCESSING' AND lease_until=a.lease_until)
 OR NOT EXISTS(SELECT FROM provisioning_security.credential_jobs WHERE job_id=a.migration_job AND state='ACTIVE') THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Migration configuration rejected';END IF;
 r:=provisioning_security.tenant_role_name(a.company_id,'migration',a.generation);
 PERFORM pg_catalog.pg_advisory_xact_lock(
  pg_catalog.hashtextextended('TENANT_ADMISSION_ACL|'||current_database(),0));
 EXECUTE format('GRANT USAGE ON SCHEMA tenant_admission TO %I',r);
 EXECUTE format('GRANT EXECUTE ON FUNCTION tenant_admission.bind_provisioning_step(uuid) TO %I',r);
 EXECUTE format('ALTER ROLE %I SET transaction_timeout=''15s''',r);
 EXECUTE format('ALTER ROLE %I SET statement_timeout=''15s''',r);
 EXECUTE format('ALTER ROLE %I SET idle_in_transaction_session_timeout=''15s''',r);
 EXECUTE format('ALTER ROLE %I SET lock_timeout=''1s''',r);
END;$$;
CREATE FUNCTION provisioning_security.activate_tenant_attempt(p_attempt uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET createrole_self_grant='' SET lock_timeout='1s' AS $$
DECLARE a platform.tenant_provisioning_attempts%ROWTYPE;r name;o name;schema_name text;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO STRICT a FROM platform.tenant_provisioning_attempts WHERE id=p_attempt FOR UPDATE NOWAIT;
 IF a.state<>'MIGRATED' OR a.lease_until<clock_timestamp()+interval '20 seconds'
 OR NOT EXISTS(SELECT FROM billing.provisioning_outbox WHERE id=a.event_id AND lease_token=a.claim_token AND state='PROCESSING' AND lease_until=a.lease_until)
 OR NOT EXISTS(SELECT FROM provisioning_security.credential_jobs WHERE job_id=a.migration_job AND state='REVOKED') THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Runtime activation assignment rejected';END IF;
 UPDATE provisioning_security.credential_jobs SET activation_permitted=true WHERE job_id=a.runtime_job AND state='STAGED';
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Staged runtime credential missing';END IF;
 PERFORM provisioning_security.manage_tenant_credential(a.runtime_job,'ACTIVATE');
 r:=provisioning_security.tenant_role_name(a.company_id,'runtime',a.generation);o:=provisioning_security.tenant_role_name(a.company_id,'owner',a.generation);
 schema_name:='tenant_'||replace(a.company_id::text,'-','');
 EXECUTE format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT TRUE, SET TRUE',o,current_user);
 EXECUTE format('SELECT %I.activate_tenant_resources($1,$2,$3,$4)',schema_name) USING r,a.generation,a.product_code,a.manifest_digest;
 EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',o,current_user,current_user);
 PERFORM pg_catalog.pg_advisory_xact_lock(
  pg_catalog.hashtextextended('TENANT_ADMISSION_ACL|'||current_database(),0));
 EXECUTE format('GRANT EXECUTE ON FUNCTION tenant_admission.authorize_tenant_operation(uuid) TO %I',r);
END;$$;
CREATE FUNCTION provisioning_security.maintenance_jobs()
RETURNS TABLE(job_id uuid,state text)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 RETURN QUERY SELECT j.job_id,j.state FROM provisioning_security.credential_jobs j
 WHERE (j.state IN ('DRAINING','REVOKING') AND EXISTS(SELECT FROM platform.tenant_provisioning_attempts a WHERE j.job_id IN (a.migration_job,a.runtime_job)))
 OR EXISTS(SELECT FROM platform.tenant_provisioning_attempts a WHERE j.job_id IN (a.migration_job,a.runtime_job) AND a.state IN ('REVIEW','QUARANTINED') AND j.state<>'REVOKED')
 OR EXISTS(SELECT FROM platform.tenant_provisioning_attempts a WHERE j.job_id IN (a.migration_job,a.runtime_job)
 AND a.lease_until<=clock_timestamp() AND a.state IN ('CLAIMED','EXECUTING','MIGRATED') AND j.state<>'REVOKED')
 OR EXISTS(SELECT FROM platform.tenant_runtime_renewals r WHERE r.job_id=j.job_id AND (r.state='PENDING' AND r.deadline<=clock_timestamp() OR j.state IN ('DRAINING','REVOKING')) AND j.state<>'REVOKED') LIMIT 25;
END;$$;
CREATE FUNCTION provisioning_security.reap_tenant_workers() RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE a record;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 FOR a IN SELECT * FROM platform.tenant_provisioning_attempts WHERE lease_until<=clock_timestamp() AND state IN ('CLAIMED','EXECUTING','MIGRATED') ORDER BY lease_until LIMIT 25 LOOP
  PERFORM provisioning_security.confirm_fenced_attempt(a.id);
 END LOOP;
 UPDATE platform.tenant_runtime_renewals r SET state='REVOKED' WHERE r.state='PENDING'
 AND EXISTS(SELECT FROM provisioning_security.credential_jobs j WHERE j.job_id=r.job_id AND j.state='REVOKED');
 DELETE FROM platform.tenant_budget_instance b WHERE EXISTS(SELECT FROM platform.tenant_workers w WHERE w.id=b.id
 AND NOT EXISTS(SELECT FROM pg_stat_activity p WHERE p.pid=w.backend_pid AND p.backend_start=w.backend_start)
 AND NOT EXISTS(SELECT FROM platform.tenant_provisioning_attempts a WHERE a.worker=w.id AND a.state IN ('CLAIMED','EXECUTING','MIGRATED')));
END;$$;
CREATE FUNCTION provisioning_security.prepare_runtime_renewal() RETURNS uuid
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
 WHERE k.state='ACTIVE' AND NOT EXISTS(SELECT FROM platform.tenant_runtime_renewals rr WHERE rr.company_id=k.company AND rr.state='PENDING')
 GROUP BY k.company,k.expires_at HAVING max(sp.valid_until)>greatest(k.expires_at,clock_timestamp()) ORDER BY k.company LIMIT 1;
 IF NOT FOUND THEN RETURN NULL;END IF;
 IF NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||candidate.company,0)) THEN RETURN NULL;END IF;
 PERFORM FROM platform.auth_companies WHERE id=candidate.company AND status='ACTIVE' FOR SHARE NOWAIT;
 SELECT COALESCE(max(generation),0)+1 INTO g FROM provisioning_security.credential_jobs WHERE company_id=candidate.company;
 INSERT INTO provisioning_security.credential_jobs(job_id,company_id,purpose,generation,deadline,expires_at)
 VALUES(job,candidate.company,'RUNTIME',g,deadline,candidate.until_time+interval '45 seconds');
 INSERT INTO platform.tenant_runtime_renewals VALUES(job,candidate.company,g,deadline,candidate.until_time+interval '45 seconds','PENDING');
 RETURN job;
END;$$;
CREATE FUNCTION provisioning_security.finalize_runtime_renewal(p_job uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET createrole_self_grant='' SET lock_timeout='1s' AS $$
DECLARE renewal platform.tenant_runtime_renewals%ROWTYPE;resource record;r name;o name;until_time timestamptz;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO STRICT renewal FROM platform.tenant_runtime_renewals WHERE job_id=p_job;
 PERFORM FROM platform.auth_companies WHERE id=renewal.company_id AND status='ACTIVE' FOR SHARE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Renewal company is unavailable';END IF;
 PERFORM FROM platform.catalog_products p JOIN platform.tenant_product_resources pr ON pr.product_code=p.code
 WHERE pr.company_id=renewal.company_id AND pr.state='READY' AND p.availability='AVAILABLE' AND p.provisioning_supported FOR SHARE OF p,pr NOWAIT;
 PERFORM FROM billing.subscription_periods WHERE company_id=renewal.company_id AND state='ALLOCATED' ORDER BY product_id,sequence FOR SHARE NOWAIT;
 SELECT max(sp.valid_until) INTO until_time FROM billing.subscription_periods sp JOIN platform.catalog_products p ON p.id=sp.product_id
 JOIN platform.tenant_product_resources pr ON pr.product_code=p.code AND pr.company_id=sp.company_id AND pr.state='READY'
 WHERE sp.company_id=renewal.company_id AND sp.state='ALLOCATED' AND p.availability='AVAILABLE' AND p.provisioning_supported;
 SELECT * INTO STRICT renewal FROM platform.tenant_runtime_renewals WHERE job_id=p_job FOR UPDATE NOWAIT;
 IF renewal.state<>'PENDING' OR renewal.deadline<clock_timestamp()+interval '20 seconds' OR until_time<=clock_timestamp()
 OR renewal.expires_at>until_time+interval '45 seconds'
 OR NOT EXISTS(SELECT FROM platform.tenant_registry WHERE company_id=renewal.company_id AND state='BASE_READY') THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Current runtime renewal authority rejected';END IF;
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
END;$$;
