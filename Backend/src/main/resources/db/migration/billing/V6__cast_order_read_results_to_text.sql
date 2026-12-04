CREATE OR REPLACE FUNCTION billing.get_order(
    p_session uuid,p_account uuid,p_company uuid,p_hostname text,p_order uuid)
RETURNS TABLE(
    id uuid,account_id uuid,company_id uuid,product_code text,plan_code text,plan_name text,
    plan_version_id uuid,amount numeric,currency text,subscription_term_seconds integer,
    feature_snapshot jsonb,state text,version bigint,created_at timestamptz,expires_at timestamptz)
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    IF p_session IS NULL OR p_account IS NULL OR p_company IS NULL OR p_hostname IS NULL OR p_order IS NULL
       OR NOT platform.authorize_company_session(p_session,p_account,p_company,p_hostname,'company.billing.read') THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Billing order read denied';
    END IF;
    RETURN QUERY
    SELECT o.id,o.account_id,o.company_id,o.product_code::text,o.plan_code::text,o.plan_name::text,
           o.plan_version_id,o.amount,o.currency::text,o.subscription_term_seconds,
           o.feature_snapshot,o.state::text,o.version,o.created_at,o.expires_at
      FROM billing.orders o
     WHERE o.id=p_order AND o.company_id=p_company
       AND o.account_id=p_account;
END;
$$;

CREATE OR REPLACE FUNCTION billing.list_company_orders(
    p_session uuid,p_account uuid,p_company uuid,p_hostname text,p_limit integer,p_offset integer)
RETURNS TABLE(
    id uuid,account_id uuid,company_id uuid,product_code text,plan_code text,plan_name text,
    plan_version_id uuid,amount numeric,currency text,subscription_term_seconds integer,
    state text,version bigint,created_at timestamptz,expires_at timestamptz,total_count bigint)
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    IF p_session IS NULL OR p_account IS NULL OR p_company IS NULL OR p_hostname IS NULL
       OR p_limit IS NULL OR p_limit<1 OR p_limit>100
       OR p_offset IS NULL OR p_offset<0 OR p_offset>10000
       OR NOT platform.authorize_company_session(p_session,p_account,p_company,p_hostname,'company.billing.read') THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Billing order list denied';
    END IF;
    RETURN QUERY
    SELECT o.id,o.account_id,o.company_id,o.product_code::text,o.plan_code::text,o.plan_name::text,
           o.plan_version_id,o.amount,o.currency::text,o.subscription_term_seconds,
           o.state::text,o.version,o.created_at,o.expires_at,count(*) OVER()
      FROM billing.orders o
     WHERE o.company_id=p_company AND o.account_id=p_account
     ORDER BY o.created_at DESC,o.id
     LIMIT p_limit OFFSET p_offset;
END;
$$;
