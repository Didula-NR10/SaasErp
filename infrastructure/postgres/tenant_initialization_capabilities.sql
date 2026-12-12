-- Included once by the separate administrator installer; never loaded by central or tenant Flyway.
CREATE FUNCTION provisioning_security.initialize_tenant_foundation(p_event uuid,p_token uuid,p_correlation uuid)
RETURNS text LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp
SET createrole_self_grant='' SET lock_timeout='1s' AS $$
DECLARE plan record; owner_role name; runtime_role name; migration_role name;
 suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
 invalid boolean:=false; first_initialization boolean:=false; marker record;
BEGIN
 IF suffix IS NULL OR current_user<>'hich_security_owner_'||suffix OR session_user<>'hich_issuer_'||suffix
    OR current_setting('statement_timeout')::interval NOT BETWEEN interval '1 millisecond' AND interval '15 seconds' THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant initialization authority rejected';END IF;
 SELECT * INTO plan FROM platform.reserve_tenant_resource(p_event,p_token,p_correlation);
 IF plan.foundation_state NOT IN ('RESERVED','BASE_READY') THEN RETURN plan.foundation_state;END IF;
 owner_role:=provisioning_security.tenant_role_name(plan.company_id,'owner',plan.generation);
 runtime_role:=provisioning_security.tenant_role_name(plan.company_id,'runtime',plan.generation);
 migration_role:=provisioning_security.tenant_role_name(plan.company_id,'migration',plan.generation);
 IF plan.foundation_state='RESERVED' THEN
  IF EXISTS(SELECT FROM pg_namespace WHERE nspname=plan.schema_name)
     OR EXISTS(SELECT FROM pg_roles WHERE rolname IN (owner_role,runtime_role,migration_role))
     OR EXISTS(SELECT FROM provisioning_security.authority_requests WHERE company_id=plan.company_id) THEN
   invalid:=true;
  ELSE
   UPDATE platform.tenant_registry SET state='INITIALIZING' WHERE company_id=plan.company_id;
   BEGIN
    INSERT INTO provisioning_security.authority_requests(job_id,company_id,generation,expires_at)
    VALUES(plan.foundation_job,plan.company_id,plan.generation,plan.lease_until);
    PERFORM provisioning_security.prepare_tenant_authority(plan.foundation_job);
    -- Only the assigned NOLOGIN owner can own the fixed bootstrap marker. No caller SQL or object names.
    EXECUTE format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT TRUE, SET TRUE',owner_role,current_user);
    EXECUTE format('CREATE TABLE %I._tenant_initialization (singleton boolean PRIMARY KEY CHECK(singleton), company_id uuid NOT NULL, foundation_job uuid NOT NULL, manifest_digest text NOT NULL)',plan.schema_name);
    EXECUTE format('REVOKE ALL ON TABLE %I._tenant_initialization FROM PUBLIC',plan.schema_name);
    EXECUTE format('INSERT INTO %I._tenant_initialization VALUES(true,$1,$2,$3)',plan.schema_name)
     USING plan.company_id,plan.foundation_job,plan.manifest_digest;
    EXECUTE format('ALTER TABLE %I._tenant_initialization OWNER TO %I',plan.schema_name,owner_role);
    EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',owner_role,current_user,current_user);
    first_initialization:=true;
   EXCEPTION WHEN duplicate_schema OR duplicate_object THEN
    invalid:=true;
   END;
  END IF;
 END IF;
 IF NOT invalid THEN
  IF NOT EXISTS(SELECT FROM pg_namespace n WHERE n.nspname=plan.schema_name AND pg_get_userbyid(n.nspowner)=owner_role)
     OR NOT EXISTS(SELECT FROM pg_roles r WHERE r.rolname=owner_role AND NOT r.rolcanlogin AND NOT r.rolinherit
       AND NOT r.rolsuper AND NOT r.rolcreaterole AND NOT r.rolcreatedb AND NOT r.rolreplication AND NOT r.rolbypassrls)
     OR EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=plan.schema_name
       AND (c.relname<>'_tenant_initialization' AND c.relname<>'_tenant_initialization_pkey'
            OR pg_get_userbyid(c.relowner)<>owner_role))
     OR NOT EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=plan.schema_name
         AND c.relname='_tenant_initialization' AND c.relkind='r' AND pg_get_userbyid(c.relowner)=owner_role)
     OR EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=plan.schema_name)
     OR EXISTS(SELECT FROM pg_type t JOIN pg_namespace n ON n.oid=t.typnamespace WHERE n.nspname=plan.schema_name
          AND t.typname NOT IN ('_tenant_initialization','__tenant_initialization'))
     OR EXISTS(SELECT FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
          WHERE n.nspname=plan.schema_name AND NOT t.tgisinternal)
     OR (SELECT count(*) FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace
          WHERE n.nspname=plan.schema_name AND c.relname='_tenant_initialization' AND a.attnum>0 AND NOT a.attisdropped)<>4
     OR EXISTS(SELECT FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace
          WHERE n.nspname=plan.schema_name AND c.relname='_tenant_initialization' AND a.attnum>0 AND NOT a.attisdropped
           AND (NOT a.attnotnull OR a.atthasdef OR (a.attname,a.atttypid) NOT IN
             (('singleton','boolean'::regtype),('company_id','uuid'::regtype),('foundation_job','uuid'::regtype),('manifest_digest','text'::regtype))))
     OR EXISTS(SELECT FROM pg_roles r WHERE r.rolname IN (runtime_role,migration_role)
          AND (r.rolcanlogin OR r.rolinherit OR r.rolsuper OR r.rolcreaterole OR r.rolcreatedb OR r.rolreplication OR r.rolbypassrls))
     OR EXISTS(SELECT FROM pg_auth_members m JOIN pg_roles r ON r.oid=m.member
          WHERE r.rolname IN (owner_role,runtime_role,migration_role)
           AND NOT (r.rolname=migration_role AND m.roleid=(SELECT oid FROM pg_roles WHERE rolname=owner_role)
             AND NOT m.admin_option AND NOT m.inherit_option AND m.set_option
             AND m.grantor=(SELECT oid FROM pg_roles WHERE rolname=current_user)))
     OR EXISTS(SELECT FROM pg_default_acl d CROSS JOIN LATERAL aclexplode(d.defaclacl) a
        WHERE d.defaclrole=(SELECT oid FROM pg_roles WHERE rolname=owner_role) AND a.grantee=0) THEN
   invalid:=true;
  ELSE
   -- The capability has no permanent membership in any tenant owner.
   EXECUTE format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT TRUE, SET TRUE',owner_role,current_user);
   EXECUTE format('SELECT count(*)=1 AND bool_and(company_id=$1 AND foundation_job=$2 AND manifest_digest=$3) AS verified FROM %I._tenant_initialization',plan.schema_name)
    INTO marker USING plan.company_id,plan.foundation_job,plan.manifest_digest;
   EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',owner_role,current_user,current_user);
   IF marker IS NULL OR marker.verified IS DISTINCT FROM true THEN invalid:=true;END IF;
  END IF;
 END IF;
 IF invalid THEN
  UPDATE platform.tenant_registry SET state='QUARANTINED',failure_code='FOUNDATION_CHANGED' WHERE company_id=plan.company_id;
  UPDATE platform.tenant_product_resources SET state='QUARANTINED' WHERE company_id=plan.company_id;
  INSERT INTO platform.tenant_initialization_audit(company_id,event_id,generation,manifest_digest,service_identity,action,correlation_id)
  VALUES(plan.company_id,p_event,plan.generation,plan.manifest_digest,session_user,'QUARANTINE',p_correlation);
  RETURN 'QUARANTINED';
 END IF;
 IF first_initialization THEN
  UPDATE platform.tenant_registry SET state='BASE_READY',initialized_at=clock_timestamp() WHERE company_id=plan.company_id;
  INSERT INTO platform.tenant_initialization_audit(company_id,event_id,generation,manifest_digest,service_identity,action,correlation_id)
  VALUES(plan.company_id,p_event,plan.generation,plan.manifest_digest,session_user,'BASE_READY',p_correlation);
 END IF;
 IF clock_timestamp()>=plan.lease_until THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Tenant initialization lease expired';END IF;
 RETURN 'BASE_READY';
END;$$;
REVOKE ALL ON FUNCTION provisioning_security.initialize_tenant_foundation(uuid,uuid,uuid) FROM PUBLIC;
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN
 EXECUTE format('ALTER FUNCTION provisioning_security.initialize_tenant_foundation(uuid,uuid,uuid) OWNER TO %I','hich_security_owner_'||suffix);
 EXECUTE format('GRANT EXECUTE ON FUNCTION provisioning_security.initialize_tenant_foundation(uuid,uuid,uuid) TO %I','hich_issuer_'||suffix);
END;$$;
