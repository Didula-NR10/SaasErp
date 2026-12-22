-- Included only by the separately authorized administrator installer, inside its transaction.
CREATE OR REPLACE FUNCTION provisioning_security.prepare_core_upgrade(p_job uuid,p_token uuid) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET createrole_self_grant='' SET lock_timeout='1s' AS $$
DECLARE job platform.erp_core_upgrade_jobs%ROWTYPE;credential uuid;next_generation bigint;
BEGIN
 job:=platform.lock_erp_core_upgrade(p_job,p_token);
 IF job.credential_job IS NOT NULL AND NOT EXISTS(SELECT FROM provisioning_security.credential_jobs WHERE job_id=job.credential_job AND state='REVOKED')
 OR EXISTS(SELECT FROM provisioning_security.credential_jobs WHERE company_id=job.company_id AND purpose='MIGRATION' AND state IN ('STAGED','ACTIVE','DRAINING','REVOKING'))
 THEN RAISE EXCEPTION 'Previous core executor is not fenced';END IF;
 SELECT coalesce(max(generation),0)+1 INTO next_generation FROM provisioning_security.credential_jobs WHERE company_id=job.company_id;
 credential:=gen_random_uuid();
 PERFORM platform.prepare_erp_core_upgrade(p_job,p_token,credential,next_generation);
 INSERT INTO provisioning_security.credential_jobs(job_id,company_id,purpose,generation,deadline,expires_at,activation_permitted)
 VALUES(credential,job.company_id,'MIGRATION',next_generation,job.lease_until,job.lease_until,true);
 RETURN credential;
END;$$;

CREATE OR REPLACE FUNCTION provisioning_security.configure_core_upgrade(p_job uuid,p_token uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET createrole_self_grant='' SET lock_timeout='1s' AS $$
DECLARE job platform.erp_core_upgrade_jobs%ROWTYPE;login_role name;
BEGIN
 job:=platform.lock_erp_core_upgrade(p_job,p_token);
 IF job.state<>'PREPARED' OR job.step_deadline IS NULL OR job.step_deadline<=clock_timestamp()
 OR NOT EXISTS(SELECT FROM provisioning_security.credential_jobs WHERE job_id=job.credential_job AND company_id=job.company_id
 AND purpose='MIGRATION' AND generation=job.generation AND state='ACTIVE') THEN RAISE EXCEPTION 'Core configuration rejected';END IF;
 login_role:=provisioning_security.tenant_role_name(job.company_id,'migration',job.generation);
 PERFORM pg_advisory_xact_lock(hashtextextended('TENANT_ADMISSION_ACL|'||current_database(),0));
 EXECUTE format('GRANT USAGE ON SCHEMA tenant_admission TO %I',login_role);
 EXECUTE format('GRANT EXECUTE ON FUNCTION tenant_admission.bind_provisioning_step(uuid) TO %I',login_role);
 EXECUTE format('ALTER ROLE %I SET transaction_timeout=''15s''',login_role);
 EXECUTE format('ALTER ROLE %I SET statement_timeout=''15s''',login_role);
 EXECUTE format('ALTER ROLE %I SET idle_in_transaction_session_timeout=''15s''',login_role);
 EXECUTE format('ALTER ROLE %I SET lock_timeout=''1s''',login_role);
END;$$;

CREATE OR REPLACE FUNCTION provisioning_security.inspect_core_upgrade(p_job uuid,p_token uuid) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET createrole_self_grant='' SET lock_timeout='1s' AS $$
DECLARE job platform.erp_core_upgrade_jobs%ROWTYPE;result text;
BEGIN
 job:=platform.lock_erp_core_upgrade(p_job,p_token);
 IF job.credential_job IS NOT NULL AND (NOT EXISTS(SELECT FROM provisioning_security.credential_jobs WHERE job_id=job.credential_job AND state='REVOKED')
 OR EXISTS(SELECT FROM pg_stat_activity WHERE usesysid=(SELECT oid FROM pg_roles WHERE rolname=provisioning_security.tenant_role_name(job.company_id,'migration',job.generation))))
 THEN RAISE EXCEPTION 'Core quiescence not proven';END IF;
 result:=provisioning_security.inspect_owned_tenant_schema(job.company_id,'befc2cfa91b5a051222e9ae279ce500291d8264440785d7ff4c6ec505f61d051');
 IF result='QUARANTINED' THEN PERFORM platform.quarantine_erp_core_integrity(p_job,p_token);RETURN result;END IF;
 IF result='MIGRATED' AND platform.erp_core_upgrade_ready(p_job,p_token) THEN RETURN 'MIGRATED';END IF;
 RETURN 'RESUMABLE';
END;$$;

CREATE OR REPLACE FUNCTION provisioning_security.finish_core_upgrade(p_job uuid,p_token uuid,p_outcome text) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET createrole_self_grant='' SET lock_timeout='1s' AS $$
DECLARE job platform.erp_core_upgrade_jobs%ROWTYPE;runtime_role name;owner_role name;generation_value bigint;
BEGIN
 job:=platform.lock_erp_core_upgrade(p_job,p_token);
 IF job.credential_job IS NOT NULL AND (NOT EXISTS(SELECT FROM provisioning_security.credential_jobs WHERE job_id=job.credential_job AND state='REVOKED')
 OR EXISTS(SELECT FROM pg_stat_activity WHERE usesysid=(SELECT oid FROM pg_roles WHERE rolname=provisioning_security.tenant_role_name(job.company_id,'migration',job.generation))))
 THEN RAISE EXCEPTION 'Core completion requires quiescence';END IF;
 IF p_outcome='COMPLETED' THEN
  IF provisioning_security.inspect_core_upgrade(p_job,p_token)<>'MIGRATED' THEN RAISE EXCEPTION 'Core inspection incomplete';END IF;
  SELECT generation INTO STRICT generation_value FROM platform.tenant_runtime_credentials WHERE company=job.company_id AND state='ACTIVE' AND expires_at>clock_timestamp() FOR SHARE NOWAIT;
  runtime_role:=provisioning_security.tenant_role_name(job.company_id,'runtime',generation_value);
  owner_role:=provisioning_security.tenant_role_name(job.company_id,'owner',1);
  EXECUTE format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT TRUE, SET TRUE',owner_role,current_user);
  EXECUTE format('GRANT SELECT ON %I.erp_core_readiness TO %I','tenant_'||replace(job.company_id::text,'-',''),runtime_role);
  EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',owner_role,current_user,current_user);
  IF NOT platform.grant_erp_core_runtime(job.company_id) THEN RAISE EXCEPTION 'Core runtime readiness missing';END IF;
 END IF;
 PERFORM platform.finish_erp_core_upgrade(p_job,p_token,p_outcome);
END;$$;
