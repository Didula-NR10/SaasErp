-- Independently versioned control stream; requires the unchanged V48/V35 base.
CREATE TABLE platform.erp_core_feature_bindings (
    product_code text NOT NULL CHECK (product_code IN ('mobile_shop','salon')),
    permission_code text NOT NULL CHECK (permission_code ~ '^erp\.[a-z]+\.[a-z]+$'),
    feature_code text NOT NULL CHECK (feature_code ~ '^erp\.[a-z]{1,32}$'),
    PRIMARY KEY(product_code,permission_code,feature_code)
);
-- Empty deliberately: no purchased terms are rewritten or new paid feature inferred.
REVOKE ALL ON platform.erp_core_feature_bindings FROM PUBLIC,hich_runtime;

CREATE TABLE platform.erp_core_readiness (
    company_id uuid PRIMARY KEY REFERENCES platform.tenant_registry(company_id) ON DELETE CASCADE,
    manifest_version integer NOT NULL CHECK (manifest_version=1),
    resource_digest char(64) NOT NULL CHECK (resource_digest ~ '^[0-9a-f]{64}$')
);
REVOKE ALL ON platform.erp_core_readiness FROM PUBLIC,hich_runtime;

CREATE FUNCTION platform.authorize_erp_core_operation(p_feature text,p_digest text) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE context platform.tenant_operation_contexts%ROWTYPE; terms jsonb; feature jsonb; expected text;
BEGIN
 SELECT * INTO STRICT context FROM platform.tenant_operation_contexts
 WHERE backend_pid=pg_backend_pid() AND backend_start=tenant_admission.current_backend_start()
 AND transaction_id=pg_current_xact_id() AND expires_at>clock_timestamp();
 expected:='hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't' END
 ||'_r_'||replace(context.company_id::text,'-','')||'_g'||context.generation;
 IF session_user IS DISTINCT FROM expected
 OR NOT platform.authorize_tenant_session(context.session_id,context.account_id,context.company_id,context.hostname,context.permission_code)
 OR platform.tenant_erp_route(context.hostname,context.product_code) IS DISTINCT FROM context.company_id
 OR NOT EXISTS(SELECT FROM platform.tenant_runtime_credentials WHERE company=context.company_id
 AND generation=context.generation AND state='ACTIVE' AND expires_at>clock_timestamp()) THEN RETURN false;END IF;
 PERFORM FROM platform.erp_core_readiness WHERE company_id=context.company_id
 AND manifest_version=1 AND resource_digest=p_digest FOR SHARE NOWAIT;
 IF NOT FOUND THEN RETURN false;END IF;
 PERFORM FROM platform.erp_core_feature_bindings WHERE product_code=context.product_code
 AND permission_code=context.permission_code AND feature_code=p_feature FOR SHARE NOWAIT;
 IF NOT FOUND THEN RETURN false;END IF;
 SELECT sp.terms INTO STRICT terms FROM billing.subscription_periods sp WHERE sp.id=context.period_id
 AND sp.company_id=context.company_id AND sp.state='ALLOCATED'
 AND sp.valid_from<=clock_timestamp() AND sp.valid_until>clock_timestamp() FOR SHARE NOWAIT;
 SELECT value INTO STRICT feature FROM jsonb_array_elements(terms->'features') WHERE value->>'code'=p_feature;
 -- Quantity usage has no trusted domain adapter in Stage 02. Fail closed, never accept a caller total.
 RETURN feature->>'valueType'='BOOLEAN' AND (feature->>'booleanValue')='true';
EXCEPTION WHEN no_data_found THEN RETURN false;
END;$$;
REVOKE ALL ON FUNCTION platform.authorize_erp_core_operation(text,text) FROM PUBLIC,hich_runtime;
-- Only the additive administrator installer grants this fixed capability to assigned tenant roles.

CREATE FUNCTION platform.erp_core_attempt_ready(p_attempt uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 RETURN EXISTS(SELECT FROM platform.tenant_provisioning_attempts a JOIN platform.erp_core_readiness r ON r.company_id=a.company_id
 WHERE a.id=p_attempt AND a.state IN ('CLAIMED','EXECUTING','MIGRATED') AND a.lease_until>clock_timestamp()
 AND r.manifest_version=1 AND r.resource_digest='03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326');
END;$$;
CREATE FUNCTION platform.invalidate_erp_core_attempt(p_attempt uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE company uuid;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT company_id INTO STRICT company FROM platform.tenant_provisioning_attempts WHERE id=p_attempt
 AND state IN ('CLAIMED','EXECUTING') AND lease_until>clock_timestamp() FOR SHARE NOWAIT;
 DELETE FROM platform.erp_core_readiness WHERE company_id=company;
END;$$;
REVOKE ALL ON FUNCTION platform.erp_core_attempt_ready(uuid),platform.invalidate_erp_core_attempt(uuid) FROM PUBLIC,hich_runtime;
