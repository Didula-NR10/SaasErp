-- Fixed tenant-owned activation hook; only the protected administrative capability can call it.
CREATE FUNCTION activate_tenant_resources(p_runtime name,p_generation bigint,p_product text,p_digest text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE binding record; schema_name name; expected name; suffix text;
BEGIN
 suffix:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
 IF suffix IS NULL OR session_user<>'hich_issuer_'||suffix OR p_generation<1
    OR p_product NOT IN ('mobile_shop','salon') OR p_digest !~ '^[0-9a-f]{64}$' THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant activation authority rejected';END IF;
 SELECT n.nspname INTO STRICT schema_name FROM pg_namespace n WHERE n.nspowner=(SELECT oid FROM pg_roles WHERE rolname=current_user)
  AND n.nspname ~ '^tenant_[0-9a-f]{32}$';
 EXECUTE format('SELECT * FROM %I._tenant_initialization WHERE singleton',schema_name) INTO STRICT binding;
 expected:=('hich_'||CASE suffix WHEN 'dev' THEN 'd' ELSE 't' END||'_r_'||replace(binding.company_id::text,'-','')||'_g'||p_generation)::name;
 IF p_runtime IS DISTINCT FROM expected OR schema_name::text<>'tenant_'||replace(binding.company_id::text,'-','') THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant runtime binding rejected';END IF;
 EXECUTE format('INSERT INTO %I.tenant_resource_manifest(product_code,manifest_version,resource_digest) VALUES($1,2,$2) ON CONFLICT(product_code) DO NOTHING',schema_name) USING p_product,p_digest;
 EXECUTE format('SELECT resource_digest=$2 AND manifest_version=2 AS verified FROM %I.tenant_resource_manifest WHERE product_code=$1',schema_name) INTO binding USING p_product,p_digest;
 IF binding.verified IS DISTINCT FROM true THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Tenant manifest changed';END IF;
 EXECUTE format('GRANT SELECT ON TABLE %I.tenant_resource_manifest TO %I',schema_name,p_runtime);
 RETURN true;
END;$$;
REVOKE ALL ON FUNCTION activate_tenant_resources(name,bigint,text,text) FROM PUBLIC;
DO $$ DECLARE schema_name text:=current_schema();suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR schema_name !~ '^tenant_[0-9a-f]{32}$' THEN RAISE EXCEPTION 'Tenant migration scope rejected';END IF;
 EXECUTE format('GRANT EXECUTE ON FUNCTION %I.activate_tenant_resources(name,bigint,text,text) TO %I',schema_name,'hich_security_owner_'||suffix);
END;$$;
