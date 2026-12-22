-- No subscription, order, payment or billing-outbox mutation belongs to this stream.
CREATE TABLE platform.erp_core_upgrade_jobs (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), company_id uuid NOT NULL REFERENCES platform.tenant_registry(company_id) ON DELETE CASCADE,
 product_code text NOT NULL CHECK(product_code IN ('mobile_shop','salon')),
 target_digest char(64) NOT NULL CHECK(target_digest='03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326'),
 token uuid NOT NULL DEFAULT gen_random_uuid(),worker uuid NOT NULL,
 state text NOT NULL CHECK(state IN ('CLAIMED','PREPARED','EXECUTING','RETRY_WAIT','COMPLETED','QUARANTINED')),
 attempts integer NOT NULL CHECK(attempts BETWEEN 1 AND 5), exhausted boolean NOT NULL DEFAULT false,
 lease_until timestamptz NOT NULL,next_attempt timestamptz NOT NULL DEFAULT clock_timestamp(),
 credential_job uuid,generation bigint,step_deadline timestamptz,migration_pid integer,migration_start timestamptz,
 UNIQUE(company_id,target_digest)
);
CREATE TABLE platform.erp_core_upgrade_receipts (
 job_id uuid PRIMARY KEY REFERENCES platform.erp_core_upgrade_jobs(id) ON DELETE CASCADE,
 token uuid NOT NULL,company_id uuid NOT NULL,target_digest char(64) NOT NULL,
 outcome text NOT NULL CHECK(outcome IN ('COMPLETED','QUARANTINED')),completed_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
REVOKE ALL ON platform.erp_core_upgrade_jobs,platform.erp_core_upgrade_receipts FROM PUBLIC,hich_runtime;
CREATE TABLE platform.erp_core_upgrade_audit (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),job_id uuid NOT NULL REFERENCES platform.erp_core_upgrade_jobs(id) ON DELETE CASCADE,
 action text NOT NULL CHECK(action IN ('CLAIM','PREPARE','BIND','RETRY','COMPLETED','QUARANTINED')),
 actor name NOT NULL,worker uuid NOT NULL,token_digest char(64) NOT NULL,generation bigint,
 occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
REVOKE ALL ON platform.erp_core_upgrade_audit FROM PUBLIC,hich_runtime;
CREATE FUNCTION platform.audit_erp_core_upgrade(p_job uuid,p_action text) RETURNS void
LANGUAGE sql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
 INSERT INTO platform.erp_core_upgrade_audit(job_id,action,actor,worker,token_digest,generation)
 SELECT id,p_action,session_user,worker,encode(sha256(convert_to(token::text,'UTF8')),'hex'),generation FROM platform.erp_core_upgrade_jobs WHERE id=p_job;
$$;

CREATE FUNCTION platform.erp_core_upgrade_eligible(p_company uuid,p_product text) RETURNS boolean
LANGUAGE sql VOLATILE SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
 SELECT EXISTS(SELECT FROM platform.tenant_registry r JOIN platform.auth_companies c ON c.id=r.company_id
 JOIN platform.tenant_product_resources resource ON resource.company_id=r.company_id
 JOIN platform.catalog_products product ON product.code=resource.product_code
 JOIN billing.subscription_periods period ON period.company_id=r.company_id AND period.product_id=product.id
 WHERE r.company_id=p_company AND r.state='BASE_READY' AND c.status='ACTIVE'
 AND resource.product_code=p_product AND resource.state='READY' AND resource.manifest_version=2
 AND resource.manifest_digest='befc2cfa91b5a051222e9ae279ce500291d8264440785d7ff4c6ec505f61d051' AND product.availability='AVAILABLE' AND product.provisioning_supported
 AND period.state='ALLOCATED' AND period.valid_from<=clock_timestamp() AND period.valid_until>clock_timestamp());
$$;

CREATE FUNCTION platform.lock_erp_core_authority(p_company uuid,p_product text) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
BEGIN
 PERFORM FROM platform.tenant_registry r JOIN platform.auth_companies c ON c.id=r.company_id
 JOIN platform.tenant_product_resources resource ON resource.company_id=r.company_id
 JOIN platform.catalog_products product ON product.code=resource.product_code
 JOIN billing.subscription_periods period ON period.company_id=r.company_id AND period.product_id=product.id
 WHERE r.company_id=p_company AND r.state='BASE_READY' AND c.status='ACTIVE' AND resource.product_code=p_product
 AND resource.state='READY' AND resource.manifest_version=2 AND resource.manifest_digest='befc2cfa91b5a051222e9ae279ce500291d8264440785d7ff4c6ec505f61d051' AND product.availability='AVAILABLE' AND product.provisioning_supported
 AND period.state='ALLOCATED' AND period.valid_from<=clock_timestamp() AND period.valid_until>clock_timestamp()
 FOR SHARE OF r,c,resource,product,period NOWAIT;
 RETURN FOUND;
END;$$;

CREATE FUNCTION platform.claim_erp_core_upgrade(p_worker uuid) RETURNS SETOF platform.erp_core_upgrade_jobs
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE job platform.erp_core_upgrade_jobs%ROWTYPE;candidate record;
BEGIN
 PERFORM platform.provisioning_identity('provisioner');
 IF NOT EXISTS(SELECT FROM platform.tenant_workers WHERE id=p_worker AND backend_pid=pg_backend_pid()
 AND backend_start=tenant_admission.current_backend_start()) THEN RAISE EXCEPTION 'Core worker binding rejected';END IF;
 -- One global active upgrade uses the existing single worker, not another unbounded work queue.
 IF NOT pg_try_advisory_xact_lock(708002) THEN RETURN;END IF;
 IF EXISTS(SELECT FROM platform.erp_core_upgrade_jobs WHERE state IN ('CLAIMED','PREPARED','EXECUTING') AND lease_until>clock_timestamp()) THEN RETURN;END IF;
 SELECT * INTO job FROM platform.erp_core_upgrade_jobs WHERE state NOT IN ('COMPLETED','QUARANTINED')
 AND lease_until<=clock_timestamp() AND next_attempt<=clock_timestamp() ORDER BY next_attempt,id LIMIT 1 FOR UPDATE SKIP LOCKED;
 IF FOUND THEN
  UPDATE platform.erp_core_upgrade_jobs SET token=gen_random_uuid(),worker=p_worker,state='CLAIMED',
   exhausted=attempts>=5,attempts=least(5,attempts+1),lease_until=clock_timestamp()+interval '45 seconds',
   step_deadline=NULL,migration_pid=NULL,migration_start=NULL WHERE id=job.id RETURNING * INTO job;
 ELSE
  IF EXISTS(SELECT FROM platform.erp_core_upgrade_jobs WHERE state NOT IN ('COMPLETED','QUARANTINED')) THEN RETURN;END IF;
  SELECT r.company_id,resource.product_code INTO candidate FROM platform.tenant_registry r
   JOIN platform.tenant_product_resources resource USING(company_id)
   WHERE platform.erp_core_upgrade_eligible(r.company_id,resource.product_code)
   AND NOT EXISTS(SELECT FROM platform.erp_core_readiness ready WHERE ready.company_id=r.company_id AND ready.resource_digest='03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326')
   AND NOT EXISTS(SELECT FROM platform.erp_core_upgrade_jobs previous WHERE previous.company_id=r.company_id)
   AND NOT EXISTS(SELECT FROM platform.tenant_provisioning_attempts a WHERE a.company_id=r.company_id AND a.state IN ('CLAIMED','EXECUTING','MIGRATED'))
   AND NOT EXISTS(SELECT FROM billing.provisioning_outbox e JOIN billing.subscriptions s ON s.id=e.subscription_id WHERE s.company_id=r.company_id AND e.state='PROCESSING' AND e.lease_until>clock_timestamp())
   ORDER BY r.company_id,resource.product_code LIMIT 1 FOR UPDATE OF r SKIP LOCKED;
  IF NOT FOUND THEN RETURN;END IF;
  IF NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_CLAIM|'||candidate.company_id,0))
  OR NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||candidate.company_id,0)) THEN RETURN;END IF;
  INSERT INTO platform.erp_core_upgrade_jobs(company_id,product_code,target_digest,worker,state,attempts,lease_until)
   VALUES(candidate.company_id,candidate.product_code,'03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326',p_worker,'CLAIMED',1,clock_timestamp()+interval '45 seconds') RETURNING * INTO job;
 END IF;
 PERFORM platform.audit_erp_core_upgrade(job.id,'CLAIM');RETURN NEXT job;
END;$$;

CREATE FUNCTION platform.lock_erp_core_upgrade(p_job uuid,p_token uuid) RETURNS platform.erp_core_upgrade_jobs
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE job platform.erp_core_upgrade_jobs%ROWTYPE;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO STRICT job FROM platform.erp_core_upgrade_jobs WHERE id=p_job AND token=p_token
 AND state NOT IN ('COMPLETED','QUARANTINED','RETRY_WAIT') AND lease_until>clock_timestamp() FOR UPDATE NOWAIT;
 IF NOT EXISTS(SELECT FROM platform.tenant_workers w WHERE w.id=job.worker AND tenant_admission.backend_matches(w.backend_pid,w.backend_start,
 ('hich_provisioner_'||CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END)::name))
 OR NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||job.company_id,0)) THEN RAISE EXCEPTION 'Core lease owner rejected';END IF;
 RETURN job;
END;$$;

CREATE FUNCTION platform.prepare_erp_core_upgrade(p_job uuid,p_token uuid,p_credential uuid,p_generation bigint) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE job platform.erp_core_upgrade_jobs%ROWTYPE;
BEGIN
 job:=platform.lock_erp_core_upgrade(p_job,p_token);
 IF job.exhausted OR job.state<>'CLAIMED' OR p_generation<1 OR p_credential IS NULL
 OR job.lease_until<clock_timestamp()+interval '20 seconds' OR NOT platform.lock_erp_core_authority(job.company_id,job.product_code)
 OR EXISTS(SELECT FROM platform.tenant_provisioning_attempts a WHERE a.company_id=job.company_id AND a.state IN ('CLAIMED','EXECUTING','MIGRATED')) THEN RAISE EXCEPTION 'Core preparation rejected';END IF;
 DELETE FROM platform.erp_core_readiness WHERE company_id=job.company_id;
 UPDATE platform.erp_core_upgrade_jobs SET state='PREPARED',credential_job=p_credential,generation=p_generation WHERE id=p_job;
 PERFORM platform.audit_erp_core_upgrade(p_job,'PREPARE');
END;$$;

CREATE FUNCTION platform.start_erp_core_upgrade(p_job uuid,p_token uuid,p_remaining integer) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE job platform.erp_core_upgrade_jobs%ROWTYPE;
BEGIN
 job:=platform.lock_erp_core_upgrade(p_job,p_token);
 IF job.state<>'PREPARED' OR job.step_deadline IS NOT NULL OR p_remaining NOT BETWEEN 1 AND 15000
 OR job.lease_until<clock_timestamp()+interval '20 seconds' THEN RAISE EXCEPTION 'Core step deadline rejected';END IF;
 UPDATE platform.erp_core_upgrade_jobs SET step_deadline=clock_timestamp()+p_remaining*interval '1 millisecond' WHERE id=p_job;
 RETURN job.credential_job;
END;$$;

CREATE FUNCTION platform.erp_core_upgrade_ready(p_job uuid,p_token uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE job platform.erp_core_upgrade_jobs%ROWTYPE;
BEGIN
 job:=platform.lock_erp_core_upgrade(p_job,p_token);
 RETURN EXISTS(SELECT FROM platform.erp_core_readiness WHERE company_id=job.company_id AND manifest_version=1 AND resource_digest=job.target_digest);
END;$$;

CREATE FUNCTION platform.bind_erp_core_upgrade(p_job uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE job platform.erp_core_upgrade_jobs%ROWTYPE;expected text;started timestamptz;
BEGIN
 SELECT * INTO STRICT job FROM platform.erp_core_upgrade_jobs WHERE id=p_job FOR UPDATE NOWAIT;
 expected:='hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't' END||'_m_'||replace(job.company_id::text,'-','')||'_g'||job.generation;
 started:=tenant_admission.current_backend_start();
 IF session_user IS DISTINCT FROM expected OR job.state<>'PREPARED' OR job.step_deadline IS NULL
 OR job.step_deadline<=clock_timestamp() OR job.lease_until<clock_timestamp()+interval '20 seconds'
 OR job.migration_pid IS NOT NULL
 OR NOT platform.erp_core_upgrade_eligible(job.company_id,job.product_code)
 OR NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||job.company_id,0)) THEN RAISE EXCEPTION 'Core migration binding rejected';END IF;
 UPDATE platform.erp_core_upgrade_jobs SET state='EXECUTING',migration_pid=pg_backend_pid(),migration_start=started WHERE id=p_job;
 PERFORM platform.audit_erp_core_upgrade(p_job,'BIND');
 RETURN true;
END;$$;

CREATE FUNCTION platform.enforce_erp_core_migration() RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE job platform.erp_core_upgrade_jobs%ROWTYPE;remaining integer;
BEGIN
 SELECT * INTO STRICT job FROM platform.erp_core_upgrade_jobs WHERE state='EXECUTING' AND migration_pid=pg_backend_pid()
 AND migration_start=tenant_admission.current_backend_start() AND session_user='hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't' END||'_m_'||replace(company_id::text,'-','')||'_g'||generation FOR SHARE NOWAIT;
 IF job.lease_until<=clock_timestamp() OR job.step_deadline IS NULL OR job.step_deadline<=clock_timestamp()
 OR NOT platform.erp_core_upgrade_eligible(job.company_id,job.product_code)
 OR NOT EXISTS(SELECT FROM platform.tenant_workers w WHERE w.id=job.worker AND tenant_admission.backend_matches(w.backend_pid,w.backend_start,
 ('hich_provisioner_'||CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END)::name))
 OR NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||job.company_id,0)) THEN RAISE EXCEPTION 'Core migration fence rejected';END IF;
 IF NOT platform.lock_erp_core_authority(job.company_id,job.product_code) THEN RAISE EXCEPTION 'Core paid authority expired';END IF;
 remaining:=floor(extract(epoch FROM job.step_deadline-clock_timestamp())*1000);
 IF remaining<1 THEN RAISE EXCEPTION 'Core migration deadline expired';END IF;
 PERFORM set_config('transaction_timeout',remaining||'ms',true);PERFORM set_config('statement_timeout',remaining||'ms',true);
 PERFORM set_config('idle_in_transaction_session_timeout',remaining||'ms',true);
END;$$;

CREATE FUNCTION platform.reserve_erp_core_nonce(p_credential uuid,p_version text) RETURNS bytea
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE counter_value bigint;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 IF NOT EXISTS(SELECT FROM platform.erp_core_upgrade_jobs WHERE credential_job=p_credential AND state='PREPARED'
 AND lease_until>=clock_timestamp()+interval '20 seconds' AND step_deadline>clock_timestamp())
 OR p_version IS NULL OR p_version !~ '^[a-zA-Z0-9_-]{1,64}$' OR current_setting('fsync')<>'on'
 OR current_setting('synchronous_commit') NOT IN ('on','remote_apply','remote_write') THEN RAISE EXCEPTION 'Core nonce authority rejected';END IF;
 UPDATE platform.tenant_credential_nonce SET counter=counter+1 WHERE purpose='MIGRATION' AND key_version=p_version
 AND counter<9223372036854775807 RETURNING counter INTO counter_value;
 IF NOT FOUND THEN RAISE EXCEPTION 'Core nonce unavailable';END IF;
 RETURN decode('00000000'||lpad(to_hex(counter_value),16,'0'),'hex');
END;$$;

CREATE FUNCTION tenant_admission.authorize_erp_core_operation(p_feature text,p_digest text) RETURNS boolean
LANGUAGE sql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
 SELECT platform.authorize_erp_core_operation(p_feature,p_digest);
$$;

CREATE FUNCTION platform.grant_erp_core_runtime(p_company uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE generation_value bigint;runtime_role text;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 IF NOT EXISTS(SELECT FROM platform.erp_core_readiness WHERE company_id=p_company AND manifest_version=1
 AND resource_digest='03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326') THEN RETURN false;END IF;
 SELECT generation INTO STRICT generation_value FROM platform.tenant_runtime_credentials WHERE company=p_company AND state='ACTIVE' AND expires_at>clock_timestamp() FOR SHARE NOWAIT;
 runtime_role:='hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't' END||'_r_'||replace(p_company::text,'-','')||'_g'||generation_value;
 IF NOT EXISTS(SELECT FROM pg_roles WHERE rolname=runtime_role AND rolcanlogin AND NOT rolsuper AND NOT rolcreatedb
 AND NOT rolcreaterole AND NOT rolbypassrls AND NOT rolreplication AND NOT rolinherit) THEN RAISE EXCEPTION 'Core grantee rejected';END IF;
 EXECUTE format('GRANT EXECUTE ON FUNCTION tenant_admission.authorize_erp_core_operation(text,text) TO %I',runtime_role);
 RETURN true;
END;$$;

CREATE FUNCTION platform.attest_erp_core_readiness(p_company uuid,p_ready boolean) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 IF p_ready IS NULL THEN RAISE EXCEPTION 'Core attestation rejected';END IF;
 IF p_ready THEN
  INSERT INTO platform.erp_core_readiness VALUES(p_company,1,'03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326') ON CONFLICT(company_id) DO NOTHING;
  IF NOT EXISTS(SELECT FROM platform.erp_core_readiness WHERE company_id=p_company AND manifest_version=1
  AND resource_digest='03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326') THEN RAISE EXCEPTION 'Core attestation conflict';END IF;
 ELSE DELETE FROM platform.erp_core_readiness WHERE company_id=p_company;END IF;
END;$$;

CREATE FUNCTION platform.finish_erp_core_upgrade(p_job uuid,p_token uuid,p_outcome text) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE job platform.erp_core_upgrade_jobs%ROWTYPE;
BEGIN
 job:=platform.lock_erp_core_upgrade(p_job,p_token);
 IF p_outcome='RETRY' THEN
  UPDATE platform.erp_core_upgrade_jobs SET state='RETRY_WAIT',lease_until=clock_timestamp(),next_attempt=clock_timestamp()+interval '1 second' WHERE id=p_job;
  DELETE FROM platform.erp_core_readiness WHERE company_id=job.company_id;PERFORM platform.audit_erp_core_upgrade(p_job,'RETRY');RETURN;
 END IF;
 IF p_outcome NOT IN ('COMPLETED','QUARANTINED') THEN RAISE EXCEPTION 'Core outcome rejected';END IF;
 IF p_outcome='COMPLETED' AND (NOT platform.lock_erp_core_authority(job.company_id,job.product_code)
 OR NOT EXISTS(SELECT FROM platform.erp_core_readiness WHERE company_id=job.company_id AND resource_digest=job.target_digest))
 THEN RAISE EXCEPTION 'Core completion evidence missing';END IF;
 IF p_outcome='QUARANTINED' THEN DELETE FROM platform.erp_core_readiness WHERE company_id=job.company_id;END IF;
 UPDATE platform.erp_core_upgrade_jobs SET state=p_outcome WHERE id=p_job;
 INSERT INTO platform.erp_core_upgrade_receipts(job_id,token,company_id,target_digest,outcome) VALUES(p_job,p_token,job.company_id,job.target_digest,p_outcome);
 PERFORM platform.audit_erp_core_upgrade(p_job,p_outcome);
END;$$;
CREATE FUNCTION platform.quarantine_erp_core_integrity(p_job uuid,p_token uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE job platform.erp_core_upgrade_jobs%ROWTYPE;
BEGIN
 job:=platform.lock_erp_core_upgrade(p_job,p_token);
 DELETE FROM platform.erp_core_readiness WHERE company_id=job.company_id;
 UPDATE platform.tenant_registry SET state='QUARANTINED' WHERE company_id=job.company_id AND state='BASE_READY';
 UPDATE platform.tenant_product_resources SET state='QUARANTINED' WHERE company_id=job.company_id AND state IN ('READY','MIGRATED','PROVISIONING');
END;$$;
CREATE FUNCTION platform.erp_core_upgrade_receipt(p_job uuid,p_token uuid) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE result text;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT outcome INTO result FROM platform.erp_core_upgrade_receipts WHERE job_id=p_job AND token=p_token;RETURN result;
END;$$;

REVOKE ALL ON FUNCTION platform.erp_core_upgrade_eligible(uuid,text),platform.claim_erp_core_upgrade(uuid),
 platform.lock_erp_core_upgrade(uuid,uuid),platform.prepare_erp_core_upgrade(uuid,uuid,uuid,bigint),platform.start_erp_core_upgrade(uuid,uuid,integer),
 platform.bind_erp_core_upgrade(uuid),platform.enforce_erp_core_migration(),platform.reserve_erp_core_nonce(uuid,text),
 tenant_admission.authorize_erp_core_operation(text,text),platform.grant_erp_core_runtime(uuid),
 platform.finish_erp_core_upgrade(uuid,uuid,text),platform.erp_core_upgrade_receipt(uuid,uuid),
 platform.attest_erp_core_readiness(uuid,boolean),platform.lock_erp_core_authority(uuid,text),platform.erp_core_upgrade_ready(uuid,uuid),
 platform.quarantine_erp_core_integrity(uuid,uuid),platform.audit_erp_core_upgrade(uuid,text) FROM PUBLIC,hich_runtime;
