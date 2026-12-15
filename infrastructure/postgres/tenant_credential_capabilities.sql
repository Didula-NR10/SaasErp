CREATE FUNCTION provisioning_security.manage_tenant_credential(
 p_job uuid,p_action text,p_verifier text DEFAULT NULL,p_key_version text DEFAULT NULL,
 p_nonce bytea DEFAULT NULL,p_ciphertext bytea DEFAULT NULL)
RETURNS text LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp
SET createrole_self_grant='' AS $credential$
DECLARE
 job provisioning_security.credential_jobs%ROWTYPE;
 old_job provisioning_security.credential_jobs%ROWTYPE;
 target_role name;owner_role name;old_role name;tenant_schema text;object_name text;
 suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
 expected_owner text;backend record;limit_interval interval;
BEGIN
 expected_owner:='hich_security_owner_'||suffix;
 IF suffix IS NULL OR current_user<>expected_owner OR session_user<>'hich_issuer_'||suffix
    OR p_job IS NULL OR p_action IS NULL OR p_action NOT IN ('STAGE','ACTIVATE','DISABLE','QUIESCE') THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Credential control authority rejected';
 END IF;
 limit_interval:=current_setting('statement_timeout')::interval;
 IF limit_interval<=interval '0' OR limit_interval>interval '15 seconds' THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Credential control deadline rejected';
 END IF;
 SELECT * INTO job FROM provisioning_security.credential_jobs WHERE job_id=p_job FOR UPDATE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Credential control target rejected'; END IF;
 IF p_action IN ('STAGE','ACTIVATE') AND
    (job.deadline<clock_timestamp()+interval '20 seconds' OR job.deadline>statement_timestamp()+interval '45 seconds'
     OR job.expires_at<=clock_timestamp()) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Credential control deadline or expiry rejected';
 END IF;
 target_role:=provisioning_security.tenant_role_name(job.company_id,lower(job.purpose),job.generation);
 owner_role:=provisioning_security.tenant_role_name(job.company_id,'owner',job.generation);
 tenant_schema:='tenant_'||replace(job.company_id::text,'-','');
 IF p_action IN ('STAGE','ACTIVATE') THEN
 IF NOT EXISTS(SELECT FROM pg_namespace WHERE nspname=tenant_schema AND pg_get_userbyid(nspowner)=owner_role)
    OR NOT EXISTS(SELECT FROM provisioning_security.authority_requests WHERE company_id=job.company_id AND state='CLOSED') THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Credential foundation ownership rejected';
 END IF;
 IF NOT EXISTS(SELECT FROM pg_roles r WHERE r.rolname=owner_role AND NOT r.rolcanlogin
    AND NOT r.rolsuper AND NOT r.rolcreatedb AND NOT r.rolcreaterole AND NOT r.rolreplication
    AND NOT r.rolbypassrls AND NOT r.rolinherit AND NOT EXISTS(SELECT FROM pg_auth_members WHERE member=r.oid))
    OR EXISTS(SELECT FROM pg_database WHERE datdba=(SELECT oid FROM pg_roles WHERE rolname=owner_role))
    OR EXISTS(SELECT FROM pg_namespace n WHERE pg_get_userbyid(n.nspowner)=owner_role AND n.nspname<>tenant_schema)
    OR EXISTS(SELECT FROM pg_namespace n WHERE n.nspname NOT IN ('pg_catalog','information_schema',tenant_schema)
       AND n.nspname !~ '^pg_' AND (has_schema_privilege(owner_role::text,n.oid,'USAGE') OR has_schema_privilege(owner_role::text,n.oid,'CREATE'))) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant owner effective authority rejected';
 END IF;
 END IF;
 IF p_action='STAGE' THEN
  IF job.state<>'APPROVED' OR p_verifier IS NULL
    OR p_verifier !~ '^SCRAM-SHA-256\$4096:[A-Za-z0-9+/]{22}==\$[A-Za-z0-9+/]{43}=:[A-Za-z0-9+/]{43}=$'
    OR p_key_version IS NULL OR p_key_version !~ '^[a-zA-Z0-9_-]{1,64}$'
    OR p_nonce IS NULL OR octet_length(p_nonce)<>12 OR p_ciphertext IS NULL OR octet_length(p_ciphertext) NOT BETWEEN 16 AND 1040 THEN
   RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Credential stage inputs rejected';
  END IF;
  IF EXISTS(SELECT FROM pg_roles WHERE rolname=target_role) THEN
   IF job.generation<>1 OR NOT EXISTS(SELECT FROM pg_roles r WHERE r.rolname=target_role
      AND NOT r.rolcanlogin AND NOT r.rolsuper AND NOT r.rolcreatedb AND NOT r.rolcreaterole
      AND NOT r.rolreplication AND NOT r.rolbypassrls AND NOT r.rolinherit
      AND EXISTS(SELECT FROM pg_auth_members m WHERE m.roleid=r.oid AND m.member=(SELECT oid FROM pg_roles WHERE rolname=current_user)
         AND m.grantor=10 AND m.admin_option AND NOT m.inherit_option AND NOT m.set_option)) THEN
    RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Existing credential role rejected';
   END IF;
  ELSE
   EXECUTE format('CREATE ROLE %I NOLOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD NULL',target_role);
   IF job.purpose='MIGRATION' THEN EXECUTE format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT FALSE, SET TRUE',owner_role,target_role);END IF;
  END IF;
  IF EXISTS(SELECT FROM pg_auth_members m WHERE m.member=(SELECT oid FROM pg_roles WHERE rolname=target_role)
      AND NOT(job.purpose='MIGRATION' AND m.roleid=(SELECT oid FROM pg_roles WHERE rolname=owner_role)
          AND NOT m.admin_option AND NOT m.inherit_option AND m.set_option
          AND m.grantor=(SELECT oid FROM pg_roles WHERE rolname=current_user)))
     OR EXISTS(SELECT FROM pg_namespace WHERE nspowner=(SELECT oid FROM pg_roles WHERE rolname=target_role))
     OR EXISTS(SELECT FROM pg_class WHERE relowner=(SELECT oid FROM pg_roles WHERE rolname=target_role))
     OR EXISTS(SELECT FROM pg_proc WHERE proowner=(SELECT oid FROM pg_roles WHERE rolname=target_role))
     OR EXISTS(SELECT FROM pg_database d CROSS JOIN (VALUES('CONNECT'),('CREATE'),('TEMP')) p(privilege)
          WHERE d.datallowconn AND (d.datname<>current_database() OR p.privilege<>'CONNECT')
          AND has_database_privilege(target_role::text,d.oid,p.privilege))
     OR EXISTS(SELECT FROM pg_namespace n WHERE n.nspname NOT IN ('pg_catalog','information_schema',tenant_schema,'tenant_admission')
          AND n.nspname !~ '^pg_' AND (has_schema_privilege(target_role::text,n.oid,'USAGE') OR has_schema_privilege(target_role::text,n.oid,'CREATE')))
     OR has_schema_privilege(target_role::text,'tenant_admission','CREATE') THEN
   RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Credential role effective authority rejected';
  END IF;
  BEGIN
   EXECUTE format('ALTER ROLE %I NOLOGIN CONNECTION LIMIT %s PASSWORD %L VALID UNTIL %L',target_role,
       CASE job.purpose WHEN 'RUNTIME' THEN 2 ELSE 1 END,p_verifier,job.expires_at::text);
  EXCEPTION
   WHEN query_canceled THEN RAISE EXCEPTION USING ERRCODE='57014',MESSAGE='Credential verifier installation canceled';
   WHEN OTHERS THEN RAISE EXCEPTION USING ERRCODE=SQLSTATE,MESSAGE='Credential verifier installation rejected';
  END;
  PERFORM pg_catalog.pg_advisory_xact_lock(
   pg_catalog.hashtextextended('TENANT_DATABASE_ACL|'||current_database(),0));
  EXECUTE format('GRANT CONNECT ON DATABASE %I TO %I',current_database(),target_role);
  IF job.purpose='RUNTIME' THEN
   INSERT INTO platform.tenant_runtime_credentials VALUES(job.company_id,job.generation,job.expires_at,p_key_version,p_nonce,p_ciphertext,'STAGED');
  ELSE
   INSERT INTO provisioning_security.migration_credential_envelopes VALUES(p_job,p_key_version,p_nonce,p_ciphertext);
  END IF;
  UPDATE provisioning_security.credential_jobs SET state='STAGED' WHERE job_id=p_job;
  RETURN 'STAGED';
 ELSIF p_action='ACTIVATE' THEN
  IF job.state<>'STAGED' OR NOT job.activation_permitted OR
     EXISTS(SELECT FROM provisioning_security.credential_jobs WHERE company_id=job.company_id AND purpose=job.purpose AND state IN ('DRAINING','REVOKING')) THEN
   RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Credential activation gate rejected';
  END IF;
  SELECT * INTO old_job FROM provisioning_security.credential_jobs WHERE company_id=job.company_id AND purpose=job.purpose AND state='ACTIVE' FOR UPDATE;
  IF FOUND THEN
   IF old_job.generation>=job.generation THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Credential generation ordering rejected';END IF;
   old_role:=provisioning_security.tenant_role_name(job.company_id,lower(job.purpose),old_job.generation);
   EXECUTE format('ALTER ROLE %I NOLOGIN',old_role);
   UPDATE provisioning_security.credential_jobs SET state='DRAINING' WHERE job_id=old_job.job_id;
   IF job.purpose='RUNTIME' THEN UPDATE platform.tenant_runtime_credentials SET state='DRAINING' WHERE company=job.company_id AND generation=old_job.generation;END IF;
  END IF;
  IF job.purpose='RUNTIME' THEN
   EXECUTE format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT TRUE, SET TRUE',owner_role,current_user);
   EXECUTE format('GRANT USAGE ON SCHEMA %I TO %I',tenant_schema,target_role);
   FOREACH object_name IN ARRAY job.manifest_tables LOOP
    IF object_name !~ '^[a-z][a-z0-9_]{0,62}$' OR object_name='flyway_schema_history' OR NOT EXISTS(
       SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=tenant_schema AND c.relname=object_name AND c.relkind='r' AND pg_get_userbyid(c.relowner)=owner_role) THEN
      RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Credential table manifest rejected';END IF;
    EXECUTE format('GRANT SELECT,INSERT,UPDATE,DELETE ON TABLE %I.%I TO %I',tenant_schema,object_name,target_role);
   END LOOP;
   FOREACH object_name IN ARRAY job.manifest_sequences LOOP
    IF object_name !~ '^[a-z][a-z0-9_]{0,62}$' OR NOT EXISTS(
       SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=tenant_schema AND c.relname=object_name AND c.relkind='S' AND pg_get_userbyid(c.relowner)=owner_role) THEN
      RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Credential sequence manifest rejected';END IF;
    EXECUTE format('GRANT USAGE ON SEQUENCE %I.%I TO %I',tenant_schema,object_name,target_role);
   END LOOP;
   EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',owner_role,current_user,current_user);
   PERFORM pg_catalog.pg_advisory_xact_lock(
    pg_catalog.hashtextextended('TENANT_ADMISSION_ACL|'||current_database(),0));
   EXECUTE format('GRANT USAGE ON SCHEMA tenant_admission TO %I',target_role);
   EXECUTE format('GRANT EXECUTE ON FUNCTION tenant_admission.bind_runtime_connection(uuid) TO %I',target_role);
   UPDATE platform.tenant_runtime_credentials SET state='ACTIVE' WHERE company=job.company_id AND generation=job.generation;
  END IF;
  EXECUTE format('ALTER ROLE %I LOGIN',target_role);
  UPDATE provisioning_security.credential_jobs SET state='ACTIVE' WHERE job_id=p_job;
  RETURN 'ACTIVE';
 ELSIF p_action='DISABLE' THEN
  IF job.state='REVOKED' THEN RETURN 'REVOKED';END IF;
  IF job.state='APPROVED' THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Unstaged credential rejected';END IF;
  EXECUTE format('ALTER ROLE %I NOLOGIN PASSWORD NULL',target_role);
  UPDATE provisioning_security.credential_jobs SET state='REVOKING',disabled_xid=pg_current_xact_id() WHERE job_id=p_job;
  IF job.purpose='RUNTIME' THEN UPDATE platform.tenant_runtime_credentials SET state='REVOKING' WHERE company=job.company_id AND generation=job.generation;END IF;
  -- Caller must COMMIT this phase before quiescence; an expiry alone is insufficient.
  RETURN 'REVOKING';
 ELSE
  IF job.state='REVOKED' THEN RETURN 'REVOKED';END IF;
  IF job.state<>'REVOKING' OR job.disabled_xid IS NULL OR job.disabled_xid=pg_current_xact_id() OR EXISTS(SELECT FROM pg_roles WHERE rolname=target_role AND rolcanlogin) THEN
   RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Committed credential disable required';END IF;
  EXECUTE format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT TRUE, SET TRUE',target_role,current_user);
  FOR backend IN SELECT pid FROM pg_stat_activity WHERE usesysid=(SELECT oid FROM pg_roles WHERE rolname=target_role) LOOP
   PERFORM pg_terminate_backend(backend.pid,1000);
  END LOOP;
  PERFORM pg_stat_clear_snapshot();
  IF EXISTS(SELECT FROM pg_stat_activity WHERE usesysid=(SELECT oid FROM pg_roles WHERE rolname=target_role)) THEN
   RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Credential sessions not quiescent';END IF;
  EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',target_role,current_user,current_user);
  EXECUTE format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT TRUE, SET TRUE',owner_role,current_user);
  EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA %I FROM %I',tenant_schema,target_role);
  EXECUTE format('REVOKE ALL ON ALL SEQUENCES IN SCHEMA %I FROM %I',tenant_schema,target_role);
  EXECUTE format('REVOKE ALL ON ALL FUNCTIONS IN SCHEMA %I FROM %I',tenant_schema,target_role);
  EXECUTE format('REVOKE ALL ON SCHEMA %I FROM %I',tenant_schema,target_role);
  EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',owner_role,current_user,current_user);
  IF job.purpose='MIGRATION' THEN EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',owner_role,target_role,current_user);END IF;
  PERFORM pg_catalog.pg_advisory_xact_lock(
   pg_catalog.hashtextextended('TENANT_DATABASE_ACL|'||current_database(),0));
  EXECUTE format('REVOKE ALL ON DATABASE %I FROM %I',current_database(),target_role);
  IF job.purpose='RUNTIME' THEN
   PERFORM pg_catalog.pg_advisory_xact_lock(
    pg_catalog.hashtextextended('TENANT_ADMISSION_ACL|'||current_database(),0));
   EXECUTE format('REVOKE USAGE ON SCHEMA tenant_admission FROM %I',target_role);
   EXECUTE format('REVOKE EXECUTE ON FUNCTION tenant_admission.bind_runtime_connection(uuid) FROM %I',target_role);
   UPDATE platform.tenant_runtime_credentials SET state='REVOKED' WHERE company=job.company_id AND generation=job.generation;
  END IF;
  UPDATE provisioning_security.credential_jobs SET state='REVOKED' WHERE job_id=p_job;
  RETURN 'REVOKED';
 END IF;
END;$credential$;
REVOKE ALL ON FUNCTION provisioning_security.manage_tenant_credential(uuid,text,text,text,bytea,bytea) FROM PUBLIC;
DO $ownership$
DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN
 EXECUTE format('GRANT CREATE ON SCHEMA provisioning_security TO %I','hich_security_owner_'||suffix);
 EXECUTE format('ALTER FUNCTION provisioning_security.manage_tenant_credential(uuid,text,text,text,bytea,bytea) OWNER TO %I','hich_security_owner_'||suffix);
 EXECUTE format('REVOKE CREATE ON SCHEMA provisioning_security FROM %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION provisioning_security.manage_tenant_credential(uuid,text,text,text,bytea,bytea) TO %I','hich_issuer_'||suffix);
END;$ownership$;

CREATE FUNCTION provisioning_security.credential_job_state(p_job uuid)
RETURNS text LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE result text;suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR session_user<>'hich_issuer_'||suffix THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Credential state authority rejected';END IF;
 SELECT state INTO result FROM provisioning_security.credential_jobs WHERE job_id=p_job;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Credential state target rejected';END IF;
 RETURN result;
END;$$;
CREATE FUNCTION provisioning_security.load_migration_credential(p_job uuid)
RETURNS TABLE(company_id uuid,generation bigint,expires_at timestamptz,key_version text,nonce bytea,ciphertext bytea,state text)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR session_user<>'hich_issuer_'||suffix THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Migration credential authority rejected';END IF;
 RETURN QUERY SELECT j.company_id,j.generation,j.expires_at,e.key_version,e.nonce,e.ciphertext,j.state
   FROM provisioning_security.credential_jobs j JOIN provisioning_security.migration_credential_envelopes e USING(job_id)
   WHERE j.job_id=p_job AND j.purpose='MIGRATION' AND j.expires_at>statement_timestamp() AND j.state IN ('STAGED','ACTIVE','DRAINING');
END;$$;
REVOKE ALL ON FUNCTION provisioning_security.credential_job_state(uuid),provisioning_security.load_migration_credential(uuid) FROM PUBLIC;
DO $read_capabilities$
DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN
 EXECUTE format('GRANT CREATE ON SCHEMA provisioning_security TO %I','hich_security_owner_'||suffix);
 EXECUTE format('ALTER FUNCTION provisioning_security.credential_job_state(uuid) OWNER TO %I','hich_security_owner_'||suffix);
 EXECUTE format('ALTER FUNCTION provisioning_security.load_migration_credential(uuid) OWNER TO %I','hich_security_owner_'||suffix);
 EXECUTE format('REVOKE CREATE ON SCHEMA provisioning_security FROM %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION provisioning_security.credential_job_state(uuid),provisioning_security.load_migration_credential(uuid) TO %I','hich_issuer_'||suffix);
END;$read_capabilities$;

CREATE FUNCTION provisioning_security.credential_job_binding(p_job uuid)
RETURNS TABLE(company_id uuid,purpose text,generation bigint,expires_at timestamptz)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR session_user<>'hich_issuer_'||suffix THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Credential binding authority rejected';END IF;
 RETURN QUERY SELECT j.company_id,j.purpose,j.generation,j.expires_at FROM provisioning_security.credential_jobs j WHERE j.job_id=p_job;
END;$$;
REVOKE ALL ON FUNCTION provisioning_security.credential_job_binding(uuid) FROM PUBLIC;
DO $binding_owner$
DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN
 EXECUTE format('GRANT CREATE ON SCHEMA provisioning_security TO %I','hich_security_owner_'||suffix);
 EXECUTE format('ALTER FUNCTION provisioning_security.credential_job_binding(uuid) OWNER TO %I','hich_security_owner_'||suffix);
 EXECUTE format('REVOKE CREATE ON SCHEMA provisioning_security FROM %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION provisioning_security.credential_job_binding(uuid) TO %I','hich_issuer_'||suffix);
END;$binding_owner$;
