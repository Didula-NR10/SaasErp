CREATE TABLE billing.orders (
    id uuid PRIMARY KEY,
    account_id uuid NOT NULL REFERENCES platform.accounts(id),
    company_id uuid NOT NULL REFERENCES platform.auth_companies(id),
    product_id uuid NOT NULL REFERENCES platform.catalog_products(id),
    plan_family_id uuid NOT NULL REFERENCES platform.catalog_plan_families(id),
    plan_version_id uuid NOT NULL REFERENCES platform.catalog_plan_versions(id),
    product_code varchar(40) NOT NULL,
    plan_code varchar(40) NOT NULL,
    plan_name varchar(120) NOT NULL,
    amount numeric(12,2) NOT NULL CHECK (amount > 0),
    currency char(3) NOT NULL CHECK (currency='LKR'),
    subscription_term_seconds integer NOT NULL CHECK (subscription_term_seconds=2592000),
    feature_snapshot jsonb NOT NULL,
    state varchar(20) NOT NULL DEFAULT 'PENDING_PAYMENT'
        CHECK (state IN ('PENDING_PAYMENT','CANCELLED','EXPIRED')),
    version bigint NOT NULL DEFAULT 1 CHECK (version>0),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    expires_at timestamptz NOT NULL,
    cancelled_at timestamptz,
    CHECK (expires_at>created_at),
    CHECK ((state='CANCELLED')=(cancelled_at IS NOT NULL)),
    CHECK (state='CANCELLED' OR cancelled_at IS NULL)
);
CREATE INDEX billing_orders_company_created_idx
    ON billing.orders(company_id,created_at DESC,id);
CREATE INDEX billing_orders_account_created_idx
    ON billing.orders(account_id,created_at DESC,id);
CREATE INDEX billing_orders_pending_expiry_idx
    ON billing.orders(expires_at,id) WHERE state='PENDING_PAYMENT';

CREATE TABLE billing.order_idempotency (
    id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
    account_id uuid NOT NULL REFERENCES platform.accounts(id),
    company_id uuid NOT NULL REFERENCES platform.auth_companies(id),
    operation varchar(32) NOT NULL CHECK (operation IN ('CREATE_ORDER','CANCEL_ORDER')),
    idempotency_digest char(64) NOT NULL CHECK (idempotency_digest ~ '^[0-9a-f]{64}$'),
    canonical_request_digest char(64) NOT NULL CHECK (canonical_request_digest ~ '^[0-9a-f]{64}$'),
    order_id uuid NOT NULL REFERENCES billing.orders(id),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE(account_id,company_id,operation,idempotency_digest)
);
CREATE INDEX billing_order_idempotency_order_idx ON billing.order_idempotency(order_id);

CREATE TABLE billing.payment_attempts (
    id uuid PRIMARY KEY,
    order_id uuid NOT NULL REFERENCES billing.orders(id) ON DELETE RESTRICT,
    attempt_number integer NOT NULL CHECK (attempt_number>0),
    provider_code varchar(24) NOT NULL CHECK (provider_code='PAYHERE'),
    provider_environment varchar(16) NOT NULL CHECK (provider_environment IN ('SANDBOX','LIVE')),
    provider_order_reference varchar(128),
    amount numeric(12,2) NOT NULL CHECK (amount>0),
    currency char(3) NOT NULL CHECK (currency='LKR'),
    state varchar(20) NOT NULL DEFAULT 'CREATED'
        CHECK (state IN ('CREATED','PENDING','UNKNOWN','SUCCEEDED','FAILED','CANCELLED','EXPIRED','REVIEW')),
    version bigint NOT NULL DEFAULT 1 CHECK (version>0),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE(order_id,attempt_number),
    UNIQUE(provider_environment,provider_order_reference),
    CONSTRAINT billing_attempt_amount_matches_order
        FOREIGN KEY (order_id) REFERENCES billing.orders(id)
);

CREATE TABLE billing.financial_audit_details (
    id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
    security_audit_event_id uuid NOT NULL UNIQUE
        REFERENCES platform.security_audit_events(id),
    order_id uuid NOT NULL REFERENCES billing.orders(id),
    company_id uuid NOT NULL REFERENCES platform.auth_companies(id),
    account_id uuid NOT NULL REFERENCES platform.accounts(id),
    operation varchar(32) NOT NULL CHECK (operation IN ('CREATE_ORDER','CANCEL_ORDER','EXPIRE_ORDER')),
    previous_state varchar(20),
    resulting_state varchar(20),
    reason_code varchar(64),
    request_digest char(64) CHECK (request_digest IS NULL OR request_digest ~ '^[0-9a-f]{64}$'),
    idempotency_digest char(64) CHECK (idempotency_digest IS NULL OR idempotency_digest ~ '^[0-9a-f]{64}$'),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX billing_financial_audit_order_idx
    ON billing.financial_audit_details(order_id,created_at DESC,id);

CREATE FUNCTION billing.create_order(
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
    v_period integer;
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

    SELECT i.order_id,i.canonical_request_digest
      INTO v_existing,v_existing_request
      FROM billing.order_idempotency i
     WHERE i.account_id=p_account AND i.company_id=p_company
       AND i.operation='CREATE_ORDER' AND i.idempotency_digest=p_idempotency_digest
     FOR UPDATE;
    IF v_existing IS NOT NULL THEN
        IF v_existing_request<>p_canonical_request_digest THEN
            RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Idempotency key reused for a different request';
        END IF;
        RETURN v_existing;
    END IF;

    SELECT p.id,f.id,p.code,f.code,f.display_name,v.price_minor_units,v.currency_code::text,
           v.billing_period_days,
           pg_catalog.coalesce(
             pg_catalog.jsonb_agg(pg_catalog.jsonb_build_object(
               'code',feature.code,'name',feature.display_name,'valueType',feature.value_type,
               'booleanValue',plan_feature.boolean_value,'quantityValue',plan_feature.quantity_value,
               'unlimited',plan_feature.unlimited,'unitCode',feature.unit_code)
               ORDER BY feature.code) FILTER (WHERE feature.id IS NOT NULL),
             '[]'::jsonb)
      INTO v_product_id,v_family_id,v_product_code,v_plan_code,v_plan_name,
           v_minor,v_currency,v_period,v_features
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
     GROUP BY p.id,f.id,p.code,f.code,f.display_name,v.price_minor_units,v.currency_code,v.billing_period_days;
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

    INSERT INTO billing.order_idempotency(
        account_id,company_id,operation,idempotency_digest,canonical_request_digest,order_id)
    VALUES(p_account,p_company,'CREATE_ORDER',p_idempotency_digest,p_canonical_request_digest,v_id);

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

CREATE FUNCTION billing.get_order(
    p_session uuid,p_account uuid,p_company uuid,p_hostname text,p_order uuid)
RETURNS TABLE(
    id uuid,account_id uuid,company_id uuid,product_code text,plan_code text,plan_name text,
    plan_version_id uuid,amount numeric,currency text,subscription_term_seconds integer,
    feature_snapshot jsonb,state text,version bigint,created_at timestamptz,expires_at timestamptz)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    IF p_session IS NULL OR p_account IS NULL OR p_company IS NULL OR p_hostname IS NULL OR p_order IS NULL
       OR NOT platform.authorize_company_session(p_session,p_account,p_company,p_hostname,'company.billing.read') THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Billing order read denied';
    END IF;
    RETURN QUERY
    SELECT o.id,o.account_id,o.company_id,o.product_code,o.plan_code,o.plan_name,
           o.plan_version_id,o.amount,o.currency,o.subscription_term_seconds,
           o.feature_snapshot,o.state,o.version,o.created_at,o.expires_at
      FROM billing.orders o
     WHERE o.id=p_order AND o.company_id=p_company
       AND o.account_id=p_account;
END;
$$;

CREATE FUNCTION billing.list_company_orders(
    p_session uuid,p_account uuid,p_company uuid,p_hostname text,p_limit integer,p_offset integer)
RETURNS TABLE(
    id uuid,account_id uuid,company_id uuid,product_code text,plan_code text,plan_name text,
    plan_version_id uuid,amount numeric,currency text,subscription_term_seconds integer,
    state text,version bigint,created_at timestamptz,expires_at timestamptz,total_count bigint)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    IF p_session IS NULL OR p_account IS NULL OR p_company IS NULL OR p_hostname IS NULL
       OR p_limit IS NULL OR p_limit<1 OR p_limit>100
       OR p_offset IS NULL OR p_offset<0 OR p_offset>10000
       OR NOT platform.authorize_company_session(p_session,p_account,p_company,p_hostname,'company.billing.read') THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Billing order list denied';
    END IF;
    RETURN QUERY
    SELECT o.id,o.account_id,o.company_id,o.product_code,o.plan_code,o.plan_name,
           o.plan_version_id,o.amount,o.currency,o.subscription_term_seconds,
           o.state,o.version,o.created_at,o.expires_at,count(*) OVER()
      FROM billing.orders o
     WHERE o.company_id=p_company AND o.account_id=p_account
     ORDER BY o.created_at DESC,o.id
     LIMIT p_limit OFFSET p_offset;
END;
$$;

CREATE FUNCTION billing.cancel_order(
    p_session uuid,p_account uuid,p_company uuid,p_hostname text,p_order uuid,
    p_expected_version bigint,p_idempotency_digest text,p_canonical_request_digest text,p_correlation uuid)
RETURNS bigint LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE
    v_order billing.orders%ROWTYPE;
    v_existing_request text;
    v_existing_order uuid;
    v_existing_version bigint;
    v_audit uuid;
BEGIN
    IF p_session IS NULL OR p_account IS NULL OR p_company IS NULL OR p_hostname IS NULL
       OR p_order IS NULL OR p_expected_version IS NULL OR p_expected_version<1
       OR p_idempotency_digest IS NULL OR p_canonical_request_digest IS NULL OR p_correlation IS NULL
       OR p_idempotency_digest !~ '^[0-9a-f]{64}$'
       OR p_canonical_request_digest !~ '^[0-9a-f]{64}$' THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid billing cancellation';
    END IF;
    IF NOT platform.authorize_company_session(p_session,p_account,p_company,p_hostname,'company.billing.cancel') THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Billing cancellation denied';
    END IF;

    SELECT i.order_id,i.canonical_request_digest
      INTO v_existing_order,v_existing_request
      FROM billing.order_idempotency i
     WHERE i.account_id=p_account AND i.company_id=p_company
       AND i.operation='CANCEL_ORDER' AND i.idempotency_digest=p_idempotency_digest
     FOR UPDATE;
    IF v_existing_order IS NOT NULL THEN
        IF v_existing_order<>p_order OR v_existing_request<>p_canonical_request_digest THEN
            RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Idempotency key reused for a different request';
        END IF;
        SELECT version INTO v_existing_version FROM billing.orders WHERE id=p_order;
        RETURN v_existing_version;
    END IF;

    SELECT * INTO v_order FROM billing.orders
     WHERE id=p_order AND account_id=p_account AND company_id=p_company
     FOR UPDATE;
    IF v_order.id IS NULL THEN
        RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Billing order unavailable';
    END IF;
    IF v_order.version<>p_expected_version THEN
        RAISE EXCEPTION USING ERRCODE='40001',MESSAGE='Billing order version changed';
    END IF;
    IF v_order.state='EXPIRED' OR v_order.expires_at<=clock_timestamp() THEN
        IF v_order.state='PENDING_PAYMENT' THEN
            UPDATE billing.orders
               SET state='EXPIRED',version=version+1
             WHERE id=p_order;
            v_audit := platform.record_security_audit(p_account,p_company,'BILLING_ORDER_EXPIRED','BILLING_ORDER',
                p_order::text,'EXPIRED',p_correlation);
            INSERT INTO billing.financial_audit_details(
                security_audit_event_id,order_id,company_id,account_id,operation,
                previous_state,resulting_state,reason_code,request_digest,idempotency_digest)
            VALUES(v_audit,p_order,p_company,p_account,'EXPIRE_ORDER','PENDING_PAYMENT','EXPIRED',
                'ORDER_DEADLINE',p_canonical_request_digest,p_idempotency_digest);
        END IF;
        RAISE EXCEPTION USING ERRCODE='P0003',MESSAGE='Billing order is expired';
    END IF;
    IF v_order.state<> 'PENDING_PAYMENT' THEN
        RAISE EXCEPTION USING ERRCODE='P0001',MESSAGE='Billing order cannot be cancelled';
    END IF;
    IF EXISTS (SELECT 1 FROM billing.payment_attempts WHERE order_id=p_order
               AND state NOT IN ('FAILED','CANCELLED','EXPIRED')) THEN
        RAISE EXCEPTION USING ERRCODE='P0001',MESSAGE='Billing order has unresolved payment activity';
    END IF;

    UPDATE billing.orders
       SET state='CANCELLED',cancelled_at=clock_timestamp(),version=version+1
     WHERE id=p_order AND version=p_expected_version;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE='40001',MESSAGE='Billing order version changed';
    END IF;
    INSERT INTO billing.order_idempotency(
        account_id,company_id,operation,idempotency_digest,canonical_request_digest,order_id)
    VALUES(p_account,p_company,'CANCEL_ORDER',p_idempotency_digest,p_canonical_request_digest,p_order);
    v_audit := platform.record_security_audit(p_account,p_company,'BILLING_ORDER_CANCELLED','BILLING_ORDER',
        p_order::text,'SUCCEEDED',p_correlation);
    INSERT INTO billing.financial_audit_details(
        security_audit_event_id,order_id,company_id,account_id,operation,
        previous_state,resulting_state,reason_code,request_digest,idempotency_digest)
    VALUES(v_audit,p_order,p_company,p_account,'CANCEL_ORDER','PENDING_PAYMENT','CANCELLED',
        'CUSTOMER_CANCELLED',p_canonical_request_digest,p_idempotency_digest);
    PERFORM platform.enqueue_stage06_notification(
        pg_catalog.gen_random_uuid(),'BILLING_ORDER_CANCELLED',p_account,p_company,
        'billing.order.cancelled',pg_catalog.jsonb_build_object('orderId',p_order,'companyId',p_company));
    RETURN p_expected_version+1;
END;
$$;

REVOKE ALL ON TABLE billing.orders,billing.order_idempotency,billing.payment_attempts,
    billing.financial_audit_details FROM PUBLIC,hich_runtime;
REVOKE ALL ON FUNCTION billing.create_order(uuid,uuid,uuid,text,uuid,text,text,bigint,timestamptz,uuid),
    billing.get_order(uuid,uuid,uuid,text,uuid),
    billing.list_company_orders(uuid,uuid,uuid,text,integer,integer),
    billing.cancel_order(uuid,uuid,uuid,text,uuid,bigint,text,text,uuid) FROM PUBLIC;
GRANT USAGE ON SCHEMA billing TO hich_runtime;
GRANT EXECUTE ON FUNCTION billing.create_order(uuid,uuid,uuid,text,uuid,text,text,bigint,timestamptz,uuid),
    billing.get_order(uuid,uuid,uuid,text,uuid),
    billing.list_company_orders(uuid,uuid,uuid,text,integer,integer),
    billing.cancel_order(uuid,uuid,uuid,text,uuid,bigint,text,text,uuid) TO hich_runtime;
