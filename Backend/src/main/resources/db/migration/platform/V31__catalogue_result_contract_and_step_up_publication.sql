DROP FUNCTION platform.catalog_public_product(text);
CREATE FUNCTION platform.catalog_public_product(p_code text)
RETURNS TABLE(product_id uuid,product_code text,display_name text,description text,purchase_available boolean)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
    SELECT p.id AS product_id,p.code::text AS product_code,p.display_name::text AS display_name,
        p.description::text AS description,
        (p.provisioning_supported AND EXISTS (
            SELECT 1 FROM platform.catalog_plan_families f
            JOIN platform.catalog_plan_versions v ON v.plan_family_id=f.id
            WHERE f.product_id=p.id AND f.availability='ACTIVE' AND v.state='PUBLISHED'))
            AS purchase_available
    FROM platform.catalog_products p
    WHERE p.code=p_code AND p.availability='AVAILABLE'
$$;

DROP FUNCTION platform.catalog_public_plans(text,integer,integer);
CREATE FUNCTION platform.catalog_public_plans(p_product_code text,p_limit integer,p_offset integer)
RETURNS TABLE(plan_id uuid,product_code text,plan_code text,plan_name text,plan_description text,
    version_id uuid,version_number integer,price_minor_units bigint,currency_code text,
    billing_period_days integer,employee_limit bigint,employee_unlimited boolean,
    storage_limit_bytes bigint,storage_unlimited boolean,support_tier_code text,
    features jsonb,total_count bigint)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    IF p_limit IS NULL OR p_limit<1 OR p_limit>100 OR p_offset IS NULL OR p_offset<0 OR p_offset>10000 THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid catalogue page';
    END IF;
    RETURN QUERY
    SELECT f.id AS plan_id,p.code::text AS product_code,f.code::text AS plan_code,
        f.display_name::text AS plan_name,f.description::text AS plan_description,
        v.id AS version_id,v.version_number AS version_number,v.price_minor_units AS price_minor_units,
        v.currency_code::text AS currency_code,v.billing_period_days AS billing_period_days,
        v.employee_limit AS employee_limit,v.employee_unlimited AS employee_unlimited,
        v.storage_limit_bytes AS storage_limit_bytes,v.storage_unlimited AS storage_unlimited,
        v.support_tier_code::text AS support_tier_code,
        COALESCE((SELECT pg_catalog.jsonb_agg(pg_catalog.jsonb_build_object(
            'code',feature.code,'name',feature.display_name,'description',feature.description,
            'valueType',feature.value_type,'booleanValue',value.boolean_value,
            'quantityValue',value.quantity_value,'unlimited',value.unlimited,'unitCode',feature.unit_code)
            ORDER BY feature.code)
            FROM platform.catalog_plan_features value
            JOIN platform.catalog_features feature ON feature.id=value.feature_id
            WHERE value.plan_version_id=v.id),'[]'::jsonb) AS features,
        count(*) OVER() AS total_count
    FROM platform.catalog_products p
    JOIN platform.catalog_plan_families f ON f.product_id=p.id
    JOIN platform.catalog_plan_versions v ON v.plan_family_id=f.id AND v.state='PUBLISHED'
    WHERE p.code=p_product_code AND p.availability='AVAILABLE' AND p.provisioning_supported
      AND f.availability='ACTIVE'
    ORDER BY f.display_order,f.code,v.version_number DESC
    LIMIT p_limit OFFSET p_offset;
END;
$$;

CREATE FUNCTION platform.catalog_transition_plan_version(
    p_session uuid,p_account uuid,p_binding_digest text,p_hostname text,p_version uuid,
    p_operation text,p_step_up uuid,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE
    v_step platform.platform_step_up_authorizations%ROWTYPE;
    v_version platform.catalog_plan_versions%ROWTYPE;
    v_details_digest text;
    v_action text;
BEGIN
    IF p_version IS NULL OR p_operation IS NULL OR p_operation NOT IN ('PUBLISH','RETIRE')
       OR p_step_up IS NULL OR p_correlation IS NULL THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid catalogue version transition';
    END IF;
    IF NOT platform.authorize_platform_session(
        p_session,p_account,p_binding_digest,p_hostname,'platform.catalog.publish') THEN
        PERFORM platform.record_security_audit(p_account,NULL,'AUTHORIZATION_DENIED','PERMISSION',
            'platform.catalog.publish','DENIED',p_correlation);
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Catalogue publication denied';
    END IF;

    v_details_digest:=pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(
        'operation='||p_operation||'&versionId='||p_version::text,'UTF8')),'hex');
    SELECT * INTO v_step FROM platform.platform_step_up_authorizations
    WHERE id=p_step_up AND platform_session_id=p_session AND account_id=p_account
      AND permission_code='platform.catalog.publish' AND target_type='RESOURCE'
      AND target_id=p_version::text AND details_digest=v_details_digest
      AND verified_at IS NOT NULL AND consumed_at IS NULL
      AND expires_at>pg_catalog.clock_timestamp()
    FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;

    SELECT * INTO v_version FROM platform.catalog_plan_versions WHERE id=p_version FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Catalogue plan version not found';
    END IF;
    IF (p_operation='PUBLISH' AND v_version.state<>'DRAFT')
       OR (p_operation='RETIRE' AND v_version.state<>'PUBLISHED') THEN
        RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Catalogue plan version state changed';
    END IF;

    UPDATE platform.catalog_plan_versions
    SET state=CASE p_operation WHEN 'PUBLISH' THEN 'PUBLISHED' ELSE 'RETIRED' END
    WHERE id=p_version;
    UPDATE platform.platform_step_up_authorizations
    SET consumed_at=pg_catalog.clock_timestamp()
    WHERE id=p_step_up AND consumed_at IS NULL;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Catalogue publication step-up unavailable';
    END IF;

    v_action:=CASE p_operation WHEN 'PUBLISH' THEN 'CATALOG_PLAN_PUBLISHED' ELSE 'CATALOG_PLAN_RETIRED' END;
    PERFORM platform.record_security_audit(p_account,NULL,'STEP_UP_CONSUMED',
        'STEP_UP',p_step_up::text,'CONSUMED',p_correlation);
    PERFORM platform.record_catalog_operation(p_account,v_action,'PLAN_VERSION',p_version,
        p_operation,v_version.revision,v_details_digest,p_correlation);
    RETURN true;
END;
$$;

REVOKE ALL ON FUNCTION platform.catalog_public_product(text),
    platform.catalog_public_plans(text,integer,integer),
    platform.catalog_transition_plan_version(uuid,uuid,text,text,uuid,text,uuid,uuid)
    FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.catalog_public_product(text),
    platform.catalog_public_plans(text,integer,integer),
    platform.catalog_transition_plan_version(uuid,uuid,text,text,uuid,text,uuid,uuid)
    TO hich_runtime;
