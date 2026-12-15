-- Additive corrections; original installed capability sources remain unchanged.
CREATE OR REPLACE FUNCTION provisioning_security.prepare_tenant_attempt(p_event uuid,p_token uuid)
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
 WHERE cl.event_id=p_event AND cl.claim_token=p_token AND tenant_admission.backend_matches(w.backend_pid,w.backend_start,('hich_provisioner_'||CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END)::name);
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
CREATE OR REPLACE FUNCTION provisioning_security.reap_tenant_workers() RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE expired_attempt record;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 FOR expired_attempt IN SELECT * FROM platform.tenant_provisioning_attempts WHERE lease_until<=clock_timestamp() AND state IN ('CLAIMED','EXECUTING','MIGRATED') ORDER BY lease_until LIMIT 25 LOOP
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
 WHERE k.state='ACTIVE' AND NOT EXISTS(SELECT FROM platform.tenant_runtime_renewals rr WHERE rr.company_id=k.company AND rr.state='PENDING')
 GROUP BY k.company,k.expires_at HAVING max(sp.valid_until)>greatest(k.expires_at,clock_timestamp()) ORDER BY k.company LIMIT 1;
 IF NOT FOUND THEN RETURN NULL;END IF;
 IF NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||candidate.company,0)) THEN RETURN NULL;END IF;
 SELECT COALESCE(max(generation),0)+1 INTO g FROM provisioning_security.credential_jobs WHERE company_id=candidate.company;
 INSERT INTO provisioning_security.credential_jobs(job_id,company_id,purpose,generation,deadline,expires_at)
 VALUES(job,candidate.company,'RUNTIME',g,deadline,candidate.until_time+interval '45 seconds');
 INSERT INTO platform.tenant_runtime_renewals VALUES(job,candidate.company,g,deadline,candidate.until_time+interval '45 seconds','PENDING');
 RETURN job;
END;$$;
CREATE OR REPLACE FUNCTION provisioning_security.finalize_runtime_renewal(p_job uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET createrole_self_grant='' SET lock_timeout='1s' AS $$
DECLARE renewal platform.tenant_runtime_renewals%ROWTYPE;resource record;r name;o name;until_time timestamptz;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO STRICT renewal FROM platform.tenant_runtime_renewals WHERE job_id=p_job;
 PERFORM platform.lock_runtime_renewal_authority(p_job);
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
