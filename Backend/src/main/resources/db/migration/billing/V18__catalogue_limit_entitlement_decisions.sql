-- Resource totals are supplied only by trusted server-side usage adapters, never browser inputs.
CREATE FUNCTION billing.check_plan_limit(p_session uuid,p_account uuid,p_company uuid,p_host text,p_permission text,
 p_product text,p_limit text,p_requested bigint) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_terms jsonb;
BEGIN
 IF p_requested IS NULL OR p_requested<0 OR p_limit IS NULL OR p_limit NOT IN ('EMPLOYEES','STORAGE_BYTES')
 OR NOT platform.authorize_company_session(p_session,p_account,p_company,p_host,p_permission) THEN RETURN false; END IF;
 SELECT p.terms INTO v_terms FROM billing.subscription_periods p JOIN platform.catalog_products c ON c.id=p.product_id
 WHERE p.company_id=p_company AND c.code=p_product AND p.state='ALLOCATED'
 AND p.valid_from<=clock_timestamp() AND clock_timestamp()<p.valid_until ORDER BY p.sequence DESC LIMIT 1;
 IF NOT FOUND THEN RETURN false; END IF;
 IF p_limit='EMPLOYEES' THEN RETURN(v_terms->>'employeeUnlimited')::boolean OR p_requested<=(v_terms->>'employeeLimit')::bigint; END IF;
 RETURN(v_terms->>'storageUnlimited')::boolean OR p_requested<=(v_terms->>'storageLimitBytes')::bigint;
END;$$;
REVOKE ALL ON FUNCTION billing.check_plan_limit(uuid,uuid,uuid,text,text,text,text,bigint) FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
GRANT EXECUTE ON FUNCTION billing.check_plan_limit(uuid,uuid,uuid,text,text,text,text,bigint) TO hich_runtime;
