-- Fixed owner-only inspection shared by provisioning and paid-period credential renewal.
CREATE OR REPLACE FUNCTION provisioning_security.inspect_owned_tenant_schema(p_company uuid,p_digest text) RETURNS text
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
 OR EXISTS(SELECT FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name AND NOT t.tgisinternal AND NOT (c.relname='flyway_schema_history' AND t.tgfoid='platform.guard_tenant_migration_history()'::regprocedure AND t.tgenabled='O' AND t.tgnargs=0 AND NOT t.tgdeferrable AND ((t.tgname='tenant_history_rows' AND t.tgtype=31) OR (t.tgname='tenant_history_truncate' AND t.tgtype=34))))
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
    IF (SELECT count(*) FROM pg_trigger WHERE tgrelid=to_regclass(format('%I.flyway_schema_history',schema_name)) AND tgname IN ('tenant_history_rows','tenant_history_truncate') AND NOT tgisinternal)<>2 THEN invalid:=true;END IF;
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
