-- Isolated representative workload data only; never install outside hich_erp_test.
\set ON_ERROR_STOP on
BEGIN;
DO $$ BEGIN
 IF current_database()<>'hich_erp_test' OR current_user<>session_user OR session_user NOT IN ('hich_dev','postgres')
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user)
 OR to_regprocedure('tenant_admission.test_cleanup_provisioning_company(uuid)') IS NULL THEN
 RAISE EXCEPTION 'Isolated workload installation rejected';END IF;
END;$$;
CREATE TABLE tenant_admission.provisioning_workload_fixtures (
 company_id uuid PRIMARY KEY REFERENCES platform.tenant_registry(company_id) ON DELETE CASCADE,
 fixture_digest text NOT NULL CHECK(fixture_digest='phase07-native-128-inventory-rows-v1')
);
REVOKE ALL ON tenant_admission.provisioning_workload_fixtures FROM PUBLIC;
CREATE FUNCTION tenant_admission.test_initialize_provisioning_workload(p_company uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE schema_name text;owner_role name;runtime_role name;
BEGIN
 IF current_database()<>'hich_erp_test' OR session_user<>'hich_tenant_credential_test_control'
 OR p_company IS NULL OR p_company::text !~ '^0[456]a00000-'
 OR NOT EXISTS(SELECT FROM platform.company_profiles p JOIN platform.tenant_registry r ON r.company_id=p.company_id
 WHERE p.company_id=p_company AND p.business_name='Phase07 native fixture' AND r.state='BASE_READY')
 OR NOT EXISTS(SELECT FROM platform.tenant_product_resources WHERE company_id=p_company AND state='READY') THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Isolated workload scope rejected';END IF;
 schema_name:='tenant_'||replace(p_company::text,'-','');owner_role:=('hich_t_o_'||replace(p_company::text,'-',''))::name;
 IF NOT EXISTS(SELECT FROM pg_namespace WHERE nspname=schema_name AND pg_get_userbyid(nspowner)=owner_role) THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Isolated workload ownership rejected';END IF;
 SELECT ('hich_t_r_'||replace(p_company::text,'-','')||'_g'||generation)::name INTO STRICT runtime_role
 FROM platform.tenant_runtime_credentials WHERE company=p_company AND state='ACTIVE' AND expires_at>clock_timestamp();
 IF NOT EXISTS(SELECT FROM tenant_admission.provisioning_workload_fixtures WHERE company_id=p_company) THEN
  IF to_regclass(format('%I.business_probe',schema_name)) IS NOT NULL THEN
   RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Existing workload objects cannot be adopted';END IF;
  EXECUTE format('CREATE TABLE %I.business_probe(id integer PRIMARY KEY,company_marker uuid NOT NULL,quantity bigint NOT NULL DEFAULT 0 CHECK(quantity>=0),version bigint NOT NULL DEFAULT 0 CHECK(version>=0))',schema_name);
  EXECUTE format('ALTER TABLE %I.business_probe OWNER TO %I',schema_name,owner_role);
  EXECUTE format('REVOKE ALL ON TABLE %I.business_probe FROM PUBLIC',schema_name);
  EXECUTE format('INSERT INTO %I.business_probe(id,company_marker) SELECT n,$1 FROM generate_series(1,128) n',schema_name) USING p_company;
  INSERT INTO tenant_admission.provisioning_workload_fixtures VALUES(p_company,'phase07-native-128-inventory-rows-v1');
 END IF;
 IF NOT EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=schema_name
 AND c.relname='business_probe' AND c.relkind='r' AND pg_get_userbyid(c.relowner)=owner_role)
 OR (SELECT count(*) FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace
 WHERE n.nspname=schema_name AND c.relname='business_probe' AND a.attnum>0 AND NOT a.attisdropped)<>4 THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Isolated workload shape changed';END IF;
 EXECUTE format('GRANT SELECT,UPDATE ON TABLE %I.business_probe TO %I',schema_name,runtime_role);
END;$$;
REVOKE ALL ON FUNCTION tenant_admission.test_initialize_provisioning_workload(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION tenant_admission.test_initialize_provisioning_workload(uuid) TO hich_tenant_credential_test_control;
COMMIT;
