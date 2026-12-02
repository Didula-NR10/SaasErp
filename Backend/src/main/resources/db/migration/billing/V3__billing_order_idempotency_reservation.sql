ALTER TABLE billing.order_idempotency
    ALTER COLUMN order_id DROP NOT NULL;

ALTER TABLE billing.order_idempotency
    ADD CONSTRAINT billing_order_idempotency_order_binding_check
    CHECK (
        (operation='CREATE_ORDER')
        OR (operation='CANCEL_ORDER' AND order_id IS NOT NULL)
    );

CREATE OR REPLACE FUNCTION billing.create_order(
    p_session uuid,p_account uuid,p_company uuid,p_hostname text,p_plan_version uuid,
    p_idempotency_digest text,p_canonical_request_digest text,p_order_limit_minor bigint,
    p_expires_at timestamptz,p_correlation uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE
    v_existing billing.orders.id%TYPE;
    v_existing_request text;
    v_id uuid:=pg_catalog.gen_random_uuid();
    v_product_id uuid;
    v_family_id uuid;
    v_product_code text;
    v_plan_code text;
    v_plan_name text;
    v_minor bigint;
    v_currency text;
    v_features jsonb;
    v_amount numeric(12,2);
    v_audit uuid;
BEGIN
    IF p_session IS NULL OR p_account IS NULL OR p_company IS NULL OR p_hostname IS NULL
       OR p_plan_version IS NULL OR p_idempotency_digest IS NULL
       OR p_canonical_request_digest IS NULL OR p_order_limit_minor IS NULL
       OR p_expires_at IS NULL OR p_correlation IS NULL
       OR p_idempotency_digest !~ '^[0-9a-f]{64}$'
       OR p_canonical_request_digest !~ '^[0-9a-f]{64}$'
       OR p_order_limit_minor<=0 THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid billing order request';
    END IF;
    IF NOT platform.authorize_company_session(p_session,p_account,p_company,p_hostname,'company.billing.purchase') THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Billing purchase denied';
    END IF;

    INSERT INTO billing.order_idempotency(
        account_id,company_id,operation,idempotency_digest,canonical_request_digest,order_id)
    VALUES(p_account,p_company,'CREATE_ORDER',p_idempotency_digest,p_canonical_request_digest,NULL)
    ON CONFLICT(account_id,company_id,operation,idempotency_digest) DO NOTHING;

    IF NOT FOUND THEN
        SELECT i.order_id,i.canonical_request_digest
          INTO v_existing,v_existing_request
          FROM billing.order_idempotency i
         WHERE i.account_id=p_account AND i.company_id=p_company
           AND i.operation='CREATE_ORDER' AND i.idempotency_digest=p_idempotency_digest
         FOR UPDATE;
        IF v_existing_request<>p_canonical_request_digest THEN
            RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Idempotency key reused for a different request';
        END IF;
        IF v_existing IS NOT NULL THEN
            RETURN v_existing;
        END IF;
    END IF;

    SELECT p.id,f.id,p.code,f.code,f.display_name,v.price_minor_units,v.currency_code::text,
           pg_catalog.coalesce(
             pg_catalog.jsonb_agg(pg_catalog.jsonb_build_object(
               'code',feature.code,'name',feature.display_name,'valueType',feature.value_type,
               'booleanValue',plan_feature.boolean_value,'quantityValue',plan_feature.quantity_value,
               'unlimited',plan_feature.unlimited,'unitCode',feature.unit_code)
               ORDER BY feature.code) FILTER (WHERE feature.id IS NOT NULL),
             '[]'::jsonb)
      INTO v_product_id,v_family_id,v_product_code,v_plan_code,v_plan_name,
           v_minor,v_currency,v_features
      FROM platform.catalog_products p
      JOIN platform.catalog_plan_families f ON f.product_id=p.id
      JOIN platform.catalog_plan_versions v ON v.plan_family_id=f.id
      LEFT JOIN platform.catalog_plan_features plan_feature ON plan_feature.plan_version_id=v.id
      LEFT JOIN platform.catalog_features feature ON feature.id=plan_feature.feature_id
     WHERE v.id=p_plan_version
       AND p.availability='AVAILABLE'
       AND p.provisioning_supported
       AND f.availability='ACTIVE'
       AND v.state='PUBLISHED'
       AND v.price_minor_units IS NOT NULL
       AND v.currency_code='LKR'
       AND v.billing_period_days=30
     GROUP BY p.id,f.id,p.code,f.code,f.display_name,v.price_minor_units,v.currency_code;
    IF v_minor IS NULL THEN
        RAISE EXCEPTION USING ERRCODE='BL002',MESSAGE='Published eligible plan unavailable';
    END IF;
    IF v_minor<=0 OR v_minor>p_order_limit_minor OR v_minor>999999999999 THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Purchase amount is outside the configured limit';
    END IF;
    IF p_expires_at<=clock_timestamp() OR p_expires_at>clock_timestamp()+interval '30 days' THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid order expiration';
    END IF;
    v_amount := v_minor::numeric(12,2)/100;

    INSERT INTO billing.orders(
        id,account_id,company_id,product_id,plan_family_id,plan_version_id,
        product_code,plan_code,plan_name,amount,currency,subscription_term_seconds,
        feature_snapshot,state,version,expires_at)
    VALUES(
        v_id,p_account,p_company,v_product_id,v_family_id,p_plan_version,
        v_product_code,v_plan_code,v_plan_name,v_amount,'LKR',2592000,
        v_features,'PENDING_PAYMENT',1,p_expires_at);

    UPDATE billing.order_idempotency
       SET order_id=v_id
     WHERE account_id=p_account AND company_id=p_company
       AND operation='CREATE_ORDER' AND idempotency_digest=p_idempotency_digest
       AND order_id IS NULL;

    v_audit := platform.record_security_audit(p_account,p_company,'BILLING_ORDER_CREATED','BILLING_ORDER',
        v_id::text,'SUCCEEDED',p_correlation);
    INSERT INTO billing.financial_audit_details(
        security_audit_event_id,order_id,company_id,account_id,operation,
        previous_state,resulting_state,reason_code,request_digest,idempotency_digest)
    VALUES(v_audit,v_id,p_company,p_account,'CREATE_ORDER',NULL,'PENDING_PAYMENT',
        'CREATED',p_canonical_request_digest,p_idempotency_digest);

    PERFORM platform.enqueue_stage06_notification(
        v_id,'BILLING_ORDER_CREATED',p_account,p_company,'billing.order.created',
        pg_catalog.jsonb_build_object('orderId',v_id,'companyId',p_company));
    RETURN v_id;
END;
$$;
