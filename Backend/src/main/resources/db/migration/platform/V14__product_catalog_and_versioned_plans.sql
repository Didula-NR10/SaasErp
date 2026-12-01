SELECT pg_catalog.set_config('hich.security.actor_id',
    '00000000-0000-0000-0000-000000000000',true);

INSERT INTO platform.authorization_permissions(scope, code) VALUES
    ('PLATFORM','platform.catalog.read'),
    ('PLATFORM','platform.catalog.manage'),
    ('PLATFORM','platform.catalog.publish');

INSERT INTO platform.authorization_role_permissions(scope, role_code, permission_code) VALUES
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.catalog.read'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.catalog.manage'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.catalog.publish'),
    ('PLATFORM','PLATFORM_ADMIN','platform.catalog.read');

ALTER TABLE platform.security_audit_events
    DROP CONSTRAINT security_audit_events_action_check;
ALTER TABLE platform.security_audit_events
    ADD CONSTRAINT security_audit_events_action_check CHECK (action IN (
        'LOGIN_SUCCEEDED','LOGIN_DENIED','AUTHORIZATION_DENIED','ROLE_CHANGED',
        'FACTOR_ADDED','FACTOR_REMOVED','FACTOR_RECOVERY_STARTED','RECOVERY_CODES_REPLACED',
        'PASSWORD_CHANGED','PASSWORD_RESET','EMAIL_VERIFIED','MFA_ENROLLMENT_APPROVED',
        'SESSION_REVOKED','SESSIONS_REVOKED','STEP_UP_CREATED','STEP_UP_SUCCEEDED',
        'STEP_UP_DENIED','STEP_UP_CONSUMED','DUAL_APPROVAL_REQUESTED',
        'DUAL_APPROVAL_GRANTED','DUAL_APPROVAL_CANCELLED','DUAL_APPROVAL_EXPIRED',
        'DUAL_APPROVAL_CONSUMED','CATALOG_PRODUCT_CREATED','CATALOG_PRODUCT_UPDATED',
        'CATALOG_PRODUCT_AVAILABILITY_CHANGED','CATALOG_PLAN_CREATED',
        'CATALOG_PLAN_DRAFT_CREATED','CATALOG_PLAN_DRAFT_UPDATED',
        'CATALOG_PLAN_PUBLISHED','CATALOG_PLAN_RETIRED','CATALOG_FEATURE_UPDATED'));

CREATE OR REPLACE FUNCTION platform.record_security_audit(
    p_actor uuid, p_company uuid, p_action text, p_target_type text,
    p_target_id text, p_outcome text, p_correlation uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_id uuid := pg_catalog.gen_random_uuid(); v_time timestamptz := pg_catalog.clock_timestamp();
BEGIN
    IF p_action NOT IN (
        'LOGIN_SUCCEEDED','LOGIN_DENIED','AUTHORIZATION_DENIED','ROLE_CHANGED',
        'FACTOR_ADDED','FACTOR_REMOVED','FACTOR_RECOVERY_STARTED','RECOVERY_CODES_REPLACED',
        'PASSWORD_CHANGED','PASSWORD_RESET','EMAIL_VERIFIED','MFA_ENROLLMENT_APPROVED',
        'SESSION_REVOKED','SESSIONS_REVOKED','STEP_UP_CREATED','STEP_UP_SUCCEEDED',
        'STEP_UP_DENIED','STEP_UP_CONSUMED','DUAL_APPROVAL_REQUESTED',
        'DUAL_APPROVAL_GRANTED','DUAL_APPROVAL_CANCELLED','DUAL_APPROVAL_EXPIRED',
        'DUAL_APPROVAL_CONSUMED','CATALOG_PRODUCT_CREATED','CATALOG_PRODUCT_UPDATED',
        'CATALOG_PRODUCT_AVAILABILITY_CHANGED','CATALOG_PLAN_CREATED',
        'CATALOG_PLAN_DRAFT_CREATED','CATALOG_PLAN_DRAFT_UPDATED',
        'CATALOG_PLAN_PUBLISHED','CATALOG_PLAN_RETIRED','CATALOG_FEATURE_UPDATED')
        OR p_target_type NOT IN ('ACCOUNT','COMPANY','MEMBERSHIP','SESSION','PERMISSION','CREDENTIAL','STEP_UP','APPROVAL','RESOURCE')
        OR p_outcome NOT IN ('SUCCEEDED','DENIED','FAILED','CANCELLED','EXPIRED','CONSUMED')
        OR p_correlation IS NULL
        OR (p_target_id IS NOT NULL AND (pg_catalog.length(p_target_id)>128 OR p_target_id !~ '^[A-Za-z0-9._:-]{1,128}$'))
        OR (p_actor IS NOT NULL AND NOT EXISTS (SELECT 1 FROM platform.accounts WHERE id=p_actor))
        OR (p_company IS NOT NULL AND NOT EXISTS (SELECT 1 FROM platform.auth_companies WHERE id=p_company))
    THEN RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Invalid security audit event'; END IF;
    INSERT INTO platform.security_audit_events(id,actor_id,company_id,action,target_type,target_id,outcome,occurred_at,correlation_id,event_digest)
    VALUES (v_id,p_actor,p_company,p_action,p_target_type,p_target_id,p_outcome,v_time,p_correlation,
        pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(pg_catalog.jsonb_build_array(
            v_id,p_actor,p_company,p_action,p_target_type,p_target_id,p_outcome,
            v_time,p_correlation)::text,'UTF8')),'hex'));
    RETURN v_id;
END;
$$;

CREATE TABLE platform.catalog_products (
    id uuid PRIMARY KEY,
    code varchar(40) NOT NULL UNIQUE CHECK (code IN ('mobile_shop','salon','bookshop','vehicle')),
    display_name varchar(100) NOT NULL CHECK (pg_catalog.length(pg_catalog.btrim(display_name)) BETWEEN 1 AND 100),
    description varchar(1000) NOT NULL DEFAULT '',
    availability varchar(16) NOT NULL DEFAULT 'DRAFT'
        CHECK (availability IN ('DRAFT','AVAILABLE','DISABLED')),
    provisioning_supported boolean NOT NULL DEFAULT false,
    display_order integer NOT NULL DEFAULT 0 CHECK (display_order >= 0),
    version bigint NOT NULL DEFAULT 1 CHECK (version > 0),
    created_at timestamptz NOT NULL DEFAULT pg_catalog.clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT pg_catalog.clock_timestamp()
);

CREATE TABLE platform.catalog_features (
    id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
    code varchar(80) NOT NULL UNIQUE CHECK (code ~ '^[a-z][a-z0-9]*(\.[a-z][a-z0-9]*){1,5}$'),
    product_id uuid REFERENCES platform.catalog_products(id) ON DELETE RESTRICT,
    display_name varchar(100) NOT NULL CHECK (pg_catalog.length(pg_catalog.btrim(display_name)) BETWEEN 1 AND 100),
    description varchar(1000) NOT NULL DEFAULT '',
    value_type varchar(16) NOT NULL CHECK (value_type IN ('BOOLEAN','QUANTITY')),
    unit_code varchar(32),
    minimum_value bigint,
    maximum_value bigint,
    implementation_status varchar(16) NOT NULL DEFAULT 'UNSUPPORTED'
        CHECK (implementation_status IN ('UNSUPPORTED','IMPLEMENTED')),
    created_at timestamptz NOT NULL DEFAULT pg_catalog.clock_timestamp(),
    CHECK ((value_type='BOOLEAN' AND unit_code IS NULL AND minimum_value IS NULL AND maximum_value IS NULL)
        OR (value_type='QUANTITY' AND unit_code ~ '^[a-z][a-z0-9_]{0,31}$'
            AND minimum_value IS NOT NULL AND minimum_value >= 0
            AND (maximum_value IS NULL OR maximum_value >= minimum_value)))
);

CREATE TABLE platform.catalog_support_tiers (
    code varchar(48) PRIMARY KEY CHECK (code ~ '^[a-z][a-z0-9._-]{0,47}$'),
    display_name varchar(100) NOT NULL CHECK (pg_catalog.length(pg_catalog.btrim(display_name)) BETWEEN 1 AND 100),
    description varchar(1000) NOT NULL DEFAULT '',
    enabled boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT pg_catalog.clock_timestamp()
);

CREATE TABLE platform.catalog_plan_families (
    id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
    product_id uuid NOT NULL REFERENCES platform.catalog_products(id) ON DELETE RESTRICT,
    code varchar(24) NOT NULL CHECK (code IN ('plus','premium')),
    display_name varchar(100) NOT NULL CHECK (pg_catalog.length(pg_catalog.btrim(display_name)) BETWEEN 1 AND 100),
    description varchar(1000) NOT NULL DEFAULT '',
    availability varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK (availability IN ('ACTIVE','DISABLED')),
    display_order integer NOT NULL DEFAULT 0 CHECK (display_order >= 0),
    created_at timestamptz NOT NULL DEFAULT pg_catalog.clock_timestamp(),
    UNIQUE(product_id,code)
);

CREATE TABLE platform.catalog_plan_versions (
    id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
    plan_family_id uuid NOT NULL REFERENCES platform.catalog_plan_families(id) ON DELETE RESTRICT,
    version_number integer NOT NULL CHECK (version_number > 0),
    revision integer NOT NULL DEFAULT 1 CHECK (revision > 0),
    state varchar(16) NOT NULL DEFAULT 'DRAFT' CHECK (state IN ('DRAFT','PUBLISHED','RETIRED')),
    idempotency_digest char(64) CHECK (idempotency_digest IS NULL OR idempotency_digest ~ '^[0-9a-f]{64}$'),
    price_minor_units bigint CHECK (price_minor_units IS NULL OR price_minor_units >= 0),
    currency_code char(3) CHECK (currency_code IS NULL OR currency_code ~ '^[A-Z]{3}$'),
    billing_period_days integer CHECK (billing_period_days IS NULL OR billing_period_days BETWEEN 1 AND 3650),
    employee_limit bigint CHECK (employee_limit IS NULL OR employee_limit >= 0),
    employee_unlimited boolean NOT NULL DEFAULT false,
    storage_limit_bytes bigint CHECK (storage_limit_bytes IS NULL OR storage_limit_bytes >= 0),
    storage_unlimited boolean NOT NULL DEFAULT false,
    support_tier_code varchar(48) REFERENCES platform.catalog_support_tiers(code) ON DELETE RESTRICT,
    created_by uuid REFERENCES platform.accounts(id),
    created_at timestamptz NOT NULL DEFAULT pg_catalog.clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT pg_catalog.clock_timestamp(),
    published_at timestamptz,
    retired_at timestamptz,
    UNIQUE(plan_family_id,version_number),
    UNIQUE(plan_family_id,idempotency_digest),
    CHECK ((price_minor_units IS NULL) = (currency_code IS NULL)),
    CHECK (employee_limit IS NULL OR NOT employee_unlimited),
    CHECK (storage_limit_bytes IS NULL OR NOT storage_unlimited),
    CHECK ((state='DRAFT' AND published_at IS NULL AND retired_at IS NULL)
        OR (state='PUBLISHED' AND published_at IS NOT NULL AND retired_at IS NULL)
        OR (state='RETIRED' AND published_at IS NOT NULL AND retired_at IS NOT NULL))
);
CREATE UNIQUE INDEX catalog_one_current_published_version
    ON platform.catalog_plan_versions(plan_family_id) WHERE state='PUBLISHED';

CREATE TABLE platform.catalog_plan_features (
    plan_version_id uuid NOT NULL REFERENCES platform.catalog_plan_versions(id) ON DELETE RESTRICT,
    feature_id uuid NOT NULL REFERENCES platform.catalog_features(id) ON DELETE RESTRICT,
    boolean_value boolean,
    quantity_value bigint,
    unlimited boolean NOT NULL DEFAULT false,
    PRIMARY KEY(plan_version_id,feature_id),
    CHECK ((boolean_value IS NOT NULL AND quantity_value IS NULL AND NOT unlimited)
        OR (boolean_value IS NULL AND
            ((quantity_value IS NOT NULL AND quantity_value >= 0 AND NOT unlimited)
             OR (quantity_value IS NULL AND unlimited))))
);

CREATE TABLE platform.catalog_operation_audit_details (
    audit_event_id uuid PRIMARY KEY REFERENCES platform.security_audit_events(id),
    entity_type varchar(24) NOT NULL CHECK (entity_type IN ('PRODUCT','PLAN_FAMILY','PLAN_VERSION','FEATURE')),
    entity_id uuid NOT NULL,
    operation varchar(48) NOT NULL,
    resulting_version bigint CHECK (resulting_version IS NULL OR resulting_version > 0),
    request_digest char(64) CHECK (request_digest IS NULL OR request_digest ~ '^[0-9a-f]{64}$')
);

CREATE FUNCTION platform.reject_catalog_audit_mutation() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
    RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Catalogue audit details are append-only';
END;
$$;
CREATE TRIGGER catalog_operation_audit_details_immutable
    BEFORE UPDATE OR DELETE ON platform.catalog_operation_audit_details
    FOR EACH ROW EXECUTE FUNCTION platform.reject_catalog_audit_mutation();

CREATE FUNCTION platform.record_catalog_operation(
    p_actor uuid, p_action text, p_entity_type text, p_entity_id uuid,
    p_operation text, p_resulting_version bigint, p_request_digest text, p_correlation uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_event uuid;
BEGIN
    IF p_entity_type NOT IN ('PRODUCT','PLAN_FAMILY','PLAN_VERSION','FEATURE')
       OR p_operation IS NULL OR pg_catalog.length(p_operation)>48
       OR (p_resulting_version IS NOT NULL AND p_resulting_version<=0)
       OR (p_request_digest IS NOT NULL AND p_request_digest !~ '^[0-9a-f]{64}$')
    THEN RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Invalid catalogue audit record'; END IF;
    v_event := platform.record_security_audit(p_actor,NULL,p_action,'RESOURCE',
        p_entity_type||':'||p_entity_id::text,'SUCCEEDED',p_correlation);
    INSERT INTO platform.catalog_operation_audit_details(
        audit_event_id,entity_type,entity_id,operation,resulting_version,request_digest)
    VALUES (v_event,p_entity_type,p_entity_id,p_operation,p_resulting_version,p_request_digest);
    RETURN v_event;
END;
$$;

CREATE FUNCTION platform.guard_catalog_product_selection() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_changed boolean;
BEGIN
    IF TG_OP='INSERT' THEN
        v_changed := NEW.selected_product_id IS NOT NULL;
    ELSE
        v_changed := NEW.selected_product_id IS DISTINCT FROM OLD.selected_product_id;
    END IF;
    IF NEW.selected_product_id IS NOT NULL AND v_changed THEN
        PERFORM 1 FROM platform.catalog_products p
        WHERE p.id=NEW.selected_product_id
          AND p.availability='AVAILABLE'
          AND p.provisioning_supported;
        IF NOT FOUND THEN
            RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='Selected product is not supported for provisioning';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;
ALTER TABLE platform.company_profiles
    ADD COLUMN selected_product_id uuid REFERENCES platform.catalog_products(id) ON DELETE RESTRICT;
CREATE TRIGGER company_profile_catalog_product_guard
    BEFORE INSERT OR UPDATE OF selected_product_id ON platform.company_profiles
    FOR EACH ROW EXECUTE FUNCTION platform.guard_catalog_product_selection();

CREATE FUNCTION platform.guard_catalog_product_mutation() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
    IF TG_OP='DELETE' THEN
        RAISE EXCEPTION USING ERRCODE='55000', MESSAGE='Catalogue product identities are immutable';
    END IF;
    IF NEW.id IS DISTINCT FROM OLD.id OR NEW.code IS DISTINCT FROM OLD.code
       OR NEW.availability IS DISTINCT FROM OLD.availability
       OR NEW.provisioning_supported IS DISTINCT FROM OLD.provisioning_supported
    THEN
        RAISE EXCEPTION USING ERRCODE='55000', MESSAGE='Catalogue product identity and availability require a controlled operation';
    END IF;
    NEW.version := OLD.version + 1;
    NEW.updated_at := pg_catalog.clock_timestamp();
    RETURN NEW;
END;
$$;
CREATE TRIGGER catalog_products_controlled_mutation
    BEFORE UPDATE OR DELETE ON platform.catalog_products
    FOR EACH ROW EXECUTE FUNCTION platform.guard_catalog_product_mutation();

CREATE FUNCTION platform.guard_catalog_plan_version_mutation() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
    IF TG_OP='DELETE' THEN
        IF OLD.state<>'DRAFT' THEN
            RAISE EXCEPTION USING ERRCODE='55000', MESSAGE='Published catalogue versions are immutable';
        END IF;
        RETURN OLD;
    END IF;
    IF OLD.state IN ('PUBLISHED','RETIRED') THEN
        IF OLD.state='PUBLISHED' AND NEW.state='RETIRED'
           AND (to_jsonb(NEW)-'state'-'retired_at'-'updated_at')
               = (to_jsonb(OLD)-'state'-'retired_at'-'updated_at') THEN
            NEW.retired_at := pg_catalog.clock_timestamp();
            NEW.updated_at := NEW.retired_at;
            RETURN NEW;
        END IF;
        RAISE EXCEPTION USING ERRCODE='55000', MESSAGE='Published catalogue versions are immutable';
    END IF;
    IF NEW.state='PUBLISHED' THEN
        IF NEW.price_minor_units IS NULL OR NEW.currency_code IS NULL
           OR NEW.billing_period_days IS NULL OR NEW.support_tier_code IS NULL
           OR (NEW.employee_limit IS NULL AND NOT NEW.employee_unlimited)
           OR (NEW.storage_limit_bytes IS NULL AND NOT NEW.storage_unlimited)
           OR NOT EXISTS (
               SELECT 1
               FROM platform.catalog_plan_families f
               JOIN platform.catalog_products p ON p.id=f.product_id
               JOIN platform.catalog_support_tiers s ON s.code=NEW.support_tier_code AND s.enabled
               WHERE f.id=NEW.plan_family_id AND f.availability='ACTIVE'
                 AND p.availability='AVAILABLE' AND p.provisioning_supported)
        THEN
            RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='Catalogue plan version is not fully configured or supported';
        END IF;
        IF EXISTS (
            SELECT 1
            FROM platform.catalog_features feature
            WHERE feature.implementation_status='IMPLEMENTED'
              AND (feature.product_id IS NULL OR feature.product_id=(
                    SELECT product_id FROM platform.catalog_plan_families WHERE id=NEW.plan_family_id))
              AND NOT EXISTS (SELECT 1 FROM platform.catalog_plan_features value
                              WHERE value.plan_version_id=NEW.id AND value.feature_id=feature.id))
        THEN
            RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='Catalogue plan version omits a supported feature';
        END IF;
        NEW.published_at := pg_catalog.clock_timestamp();
        NEW.retired_at := NULL;
    END IF;
    IF NEW.state='RETIRED' THEN
        RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='Draft catalogue version cannot be retired';
    END IF;
    NEW.updated_at := pg_catalog.clock_timestamp();
    RETURN NEW;
END;
$$;
CREATE TRIGGER catalog_plan_versions_immutable
    BEFORE UPDATE OR DELETE ON platform.catalog_plan_versions
    FOR EACH ROW EXECUTE FUNCTION platform.guard_catalog_plan_version_mutation();

CREATE FUNCTION platform.guard_catalog_plan_feature_mutation() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_version_id uuid; v_feature_id uuid; v_product_id uuid; v_feature platform.catalog_features%ROWTYPE;
    v_state text;
BEGIN
    v_version_id := COALESCE(NEW.plan_version_id,OLD.plan_version_id);
    v_feature_id := COALESCE(NEW.feature_id,OLD.feature_id);
    SELECT version.state,f.product_id INTO v_state,v_product_id
    FROM platform.catalog_plan_versions version
    JOIN platform.catalog_plan_families f ON f.id=version.plan_family_id
    WHERE version.id=v_version_id;
    IF NOT FOUND OR v_state<>'DRAFT' THEN
        RAISE EXCEPTION USING ERRCODE='55000', MESSAGE='Published catalogue feature allocations are immutable';
    END IF;
    SELECT * INTO v_feature FROM platform.catalog_features WHERE id=v_feature_id;
    IF NOT FOUND OR v_feature.implementation_status<>'IMPLEMENTED'
       OR (v_feature.product_id IS NOT NULL AND v_feature.product_id<>v_product_id)
    THEN RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='Catalogue feature is unsupported for this product'; END IF;
    IF TG_OP<>'DELETE' THEN
        IF (v_feature.value_type='BOOLEAN' AND
              (NEW.boolean_value IS NULL OR NEW.quantity_value IS NOT NULL OR NEW.unlimited))
           OR (v_feature.value_type='QUANTITY' AND
              (NEW.boolean_value IS NOT NULL
               OR (NEW.quantity_value IS NULL AND NOT NEW.unlimited)
               OR (NEW.quantity_value IS NOT NULL AND NEW.unlimited)
               OR (NEW.quantity_value IS NOT NULL AND
                   (NEW.quantity_value<v_feature.minimum_value
                    OR (v_feature.maximum_value IS NOT NULL AND NEW.quantity_value>v_feature.maximum_value)))))
        THEN RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='Invalid catalogue feature value'; END IF;
        RETURN NEW;
    END IF;
    RETURN OLD;
END;
$$;
CREATE TRIGGER catalog_plan_features_controlled_mutation
    BEFORE INSERT OR UPDATE OR DELETE ON platform.catalog_plan_features
    FOR EACH ROW EXECUTE FUNCTION platform.guard_catalog_plan_feature_mutation();

INSERT INTO platform.catalog_products(id,code,display_name,description,availability,provisioning_supported,display_order) VALUES
    ('8e8f0000-0000-4000-8000-000000000001','mobile_shop','Mobile Shop','', 'AVAILABLE',false,1),
    ('8e8f0000-0000-4000-8000-000000000002','salon','Salon','', 'AVAILABLE',false,2),
    ('8e8f0000-0000-4000-8000-000000000003','bookshop','Bookshop','', 'AVAILABLE',false,3),
    ('8e8f0000-0000-4000-8000-000000000004','vehicle','Vehicle','', 'AVAILABLE',false,4);

INSERT INTO platform.catalog_plan_families(id,product_id,code,display_name,description,display_order)
SELECT ('8e8f'||substr(md5(p.code||':'||plan.code),1,4)||'-0000-4000-8000-'||
        substr(md5(p.code||':'||plan.code),5,12))::uuid,
       p.id,plan.code,plan.display_name,'',plan.display_order
FROM platform.catalog_products p
CROSS JOIN (VALUES ('plus','Plus',1),('premium','Premium',2)) AS plan(code,display_name,display_order);

INSERT INTO platform.catalog_plan_versions(plan_family_id,version_number,state)
SELECT id,1,'DRAFT' FROM platform.catalog_plan_families;

CREATE FUNCTION platform.catalog_public_products(p_limit integer, p_offset integer)
RETURNS TABLE(product_id uuid, product_code text, display_name text, description text,
    purchase_available boolean, total_count bigint)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    IF p_limit IS NULL OR p_limit<1 OR p_limit>100 OR p_offset IS NULL OR p_offset<0 OR p_offset>10000 THEN
        RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Invalid catalogue page';
    END IF;
    RETURN QUERY
    SELECT p.id,p.code::text,p.display_name::text,p.description::text,
        (p.provisioning_supported AND EXISTS (
            SELECT 1 FROM platform.catalog_plan_families f
            JOIN platform.catalog_plan_versions v ON v.plan_family_id=f.id
            WHERE f.product_id=p.id AND f.availability='ACTIVE' AND v.state='PUBLISHED')),
        count(*) OVER()
    FROM platform.catalog_products p
    WHERE p.availability='AVAILABLE'
    ORDER BY p.display_order,p.code
    LIMIT p_limit OFFSET p_offset;
END;
$$;

CREATE FUNCTION platform.catalog_public_product(p_code text)
RETURNS TABLE(product_id uuid, product_code text, display_name text, description text,
    purchase_available boolean)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
    SELECT p.id,p.code::text,p.display_name::text,p.description::text,
        (p.provisioning_supported AND EXISTS (
            SELECT 1 FROM platform.catalog_plan_families f
            JOIN platform.catalog_plan_versions v ON v.plan_family_id=f.id
            WHERE f.product_id=p.id AND f.availability='ACTIVE' AND v.state='PUBLISHED'))
    FROM platform.catalog_products p
    WHERE p.code=p_code AND p.availability='AVAILABLE'
$$;

CREATE FUNCTION platform.catalog_public_plans(p_product_code text, p_limit integer, p_offset integer)
RETURNS TABLE(plan_id uuid, product_code text, plan_code text, plan_name text, plan_description text,
    version_id uuid, version_number integer, price_minor_units bigint, currency_code text,
    billing_period_days integer, employee_limit bigint, employee_unlimited boolean,
    storage_limit_bytes bigint, storage_unlimited boolean, support_tier_code text,
    features jsonb, total_count bigint)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    IF p_limit IS NULL OR p_limit<1 OR p_limit>100 OR p_offset IS NULL OR p_offset<0 OR p_offset>10000 THEN
        RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Invalid catalogue page';
    END IF;
    RETURN QUERY
    SELECT f.id,p.code::text,f.code::text,f.display_name::text,f.description::text,
        v.id,v.version_number,v.price_minor_units,v.currency_code::text,v.billing_period_days,
        v.employee_limit,v.employee_unlimited,v.storage_limit_bytes,v.storage_unlimited,
        v.support_tier_code::text,
        COALESCE((SELECT pg_catalog.jsonb_agg(pg_catalog.jsonb_build_object(
            'code',feature.code,'name',feature.display_name,'description',feature.description,
            'valueType',feature.value_type,'booleanValue',value.boolean_value,
            'quantityValue',value.quantity_value,'unlimited',value.unlimited,'unitCode',feature.unit_code)
            ORDER BY feature.code)
            FROM platform.catalog_plan_features value
            JOIN platform.catalog_features feature ON feature.id=value.feature_id
            WHERE value.plan_version_id=v.id),'[]'::jsonb),
        count(*) OVER()
    FROM platform.catalog_products p
    JOIN platform.catalog_plan_families f ON f.product_id=p.id
    JOIN platform.catalog_plan_versions v ON v.plan_family_id=f.id AND v.state='PUBLISHED'
    WHERE p.code=p_product_code AND p.availability='AVAILABLE' AND p.provisioning_supported
      AND f.availability='ACTIVE'
    ORDER BY f.display_order,f.code,v.version_number DESC
    LIMIT p_limit OFFSET p_offset;
END;
$$;

CREATE FUNCTION platform.catalog_admin_products(
    p_session uuid,p_account uuid,p_binding_digest text,p_hostname text,p_limit integer,p_offset integer)
RETURNS TABLE(product_id uuid,product_code text,display_name text,description text,
    availability text,provisioning_supported boolean,display_order integer,version bigint,total_count bigint)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    IF NOT platform.authorize_platform_session(p_session,p_account,p_binding_digest,p_hostname,'platform.catalog.read') THEN
        RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Catalogue access denied';
    END IF;
    IF p_limit IS NULL OR p_limit<1 OR p_limit>100 OR p_offset IS NULL OR p_offset<0 OR p_offset>10000 THEN
        RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Invalid catalogue page';
    END IF;
    RETURN QUERY SELECT p.id,p.code::text,p.display_name::text,p.description::text,
        p.availability::text,p.provisioning_supported,p.display_order,p.version,count(*) OVER()
    FROM platform.catalog_products p ORDER BY p.display_order,p.code LIMIT p_limit OFFSET p_offset;
END;
$$;

CREATE FUNCTION platform.catalog_admin_plan_versions(
    p_session uuid,p_account uuid,p_binding_digest text,p_hostname text,p_product_code text,
    p_limit integer,p_offset integer)
RETURNS TABLE(plan_id uuid,product_code text,plan_code text,plan_name text,plan_description text,
    plan_availability text,version_id uuid,version_number integer,revision integer,state text,
    price_minor_units bigint,currency_code text,billing_period_days integer,
    employee_limit bigint,employee_unlimited boolean,storage_limit_bytes bigint,storage_unlimited boolean,
    support_tier_code text,features jsonb,total_count bigint)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    IF NOT platform.authorize_platform_session(p_session,p_account,p_binding_digest,p_hostname,'platform.catalog.read') THEN
        RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Catalogue access denied';
    END IF;
    IF p_limit IS NULL OR p_limit<1 OR p_limit>100 OR p_offset IS NULL OR p_offset<0 OR p_offset>10000 THEN
        RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Invalid catalogue page';
    END IF;
    RETURN QUERY
    SELECT f.id,p.code::text,f.code::text,f.display_name::text,f.description::text,f.availability::text,
        v.id,v.version_number,v.revision,v.state::text,v.price_minor_units,v.currency_code::text,
        v.billing_period_days,v.employee_limit,v.employee_unlimited,v.storage_limit_bytes,
        v.storage_unlimited,v.support_tier_code::text,
        COALESCE((SELECT pg_catalog.jsonb_agg(pg_catalog.jsonb_build_object(
            'code',feature.code,'name',feature.display_name,'description',feature.description,
            'valueType',feature.value_type,'booleanValue',value.boolean_value,
            'quantityValue',value.quantity_value,'unlimited',value.unlimited,'unitCode',feature.unit_code)
            ORDER BY feature.code)
            FROM platform.catalog_plan_features value
            JOIN platform.catalog_features feature ON feature.id=value.feature_id
            WHERE value.plan_version_id=v.id),'[]'::jsonb),
        count(*) OVER()
    FROM platform.catalog_products p
    JOIN platform.catalog_plan_families f ON f.product_id=p.id
    JOIN platform.catalog_plan_versions v ON v.plan_family_id=f.id
    WHERE p_product_code IS NULL OR p.code=p_product_code
    ORDER BY p.code,f.display_order,f.code,v.version_number DESC
    LIMIT p_limit OFFSET p_offset;
END;
$$;

CREATE FUNCTION platform.catalog_create_draft_version(
    p_session uuid,p_account uuid,p_binding_digest text,p_hostname text,p_plan_id uuid,
    p_expected_latest_version integer,p_idempotency_digest text,p_correlation uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_family platform.catalog_plan_families%ROWTYPE; v_existing uuid; v_version integer; v_id uuid;
BEGIN
    IF NOT platform.authorize_platform_session(p_session,p_account,p_binding_digest,p_hostname,'platform.catalog.manage') THEN
        PERFORM platform.record_security_audit(p_account,NULL,'AUTHORIZATION_DENIED','PERMISSION',
            'platform.catalog.manage','DENIED',p_correlation);
        RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Catalogue access denied';
    END IF;
    IF p_idempotency_digest IS NULL OR p_idempotency_digest !~ '^[0-9a-f]{64}$'
       OR p_correlation IS NULL OR p_expected_latest_version IS NULL OR p_expected_latest_version<1
    THEN RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Invalid catalogue draft request'; END IF;
    SELECT * INTO v_family FROM platform.catalog_plan_families WHERE id=p_plan_id FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='P0002', MESSAGE='Catalogue plan not found'; END IF;
    SELECT id INTO v_existing FROM platform.catalog_plan_versions
    WHERE plan_family_id=p_plan_id AND idempotency_digest=p_idempotency_digest;
    IF FOUND THEN RETURN v_existing; END IF;
    SELECT COALESCE(max(version_number),0) INTO v_version
    FROM platform.catalog_plan_versions WHERE plan_family_id=p_plan_id;
    IF v_version<>p_expected_latest_version THEN
        RAISE EXCEPTION USING ERRCODE='40001', MESSAGE='Catalogue plan version changed';
    END IF;
    v_id := pg_catalog.gen_random_uuid();
    INSERT INTO platform.catalog_plan_versions(
        id,plan_family_id,version_number,state,idempotency_digest,created_by)
    VALUES(v_id,p_plan_id,v_version+1,'DRAFT',p_idempotency_digest,p_account);
    PERFORM platform.record_catalog_operation(p_account,'CATALOG_PLAN_DRAFT_CREATED',
        'PLAN_VERSION',v_id,'CREATE_DRAFT',v_version+1,p_idempotency_digest,p_correlation);
    RETURN v_id;
END;
$$;

CREATE FUNCTION platform.catalog_update_product_metadata(
    p_session uuid,p_account uuid,p_binding_digest text,p_hostname text,p_product_id uuid,
    p_expected_version bigint,p_display_name text,p_description text,p_display_order integer,
    p_correlation uuid)
RETURNS bigint LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_product platform.catalog_products%ROWTYPE; v_version bigint;
BEGIN
    IF NOT platform.authorize_platform_session(p_session,p_account,p_binding_digest,p_hostname,'platform.catalog.manage') THEN
        PERFORM platform.record_security_audit(p_account,NULL,'AUTHORIZATION_DENIED','PERMISSION',
            'platform.catalog.manage','DENIED',p_correlation);
        RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Catalogue access denied';
    END IF;
    IF p_correlation IS NULL OR p_expected_version IS NULL OR p_expected_version<1
       OR p_display_name IS NULL OR pg_catalog.length(pg_catalog.btrim(p_display_name)) NOT BETWEEN 1 AND 100
       OR p_description IS NULL OR pg_catalog.length(p_description)>1000
       OR p_display_order IS NULL OR p_display_order<0
    THEN RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Invalid catalogue product metadata'; END IF;
    SELECT * INTO v_product FROM platform.catalog_products WHERE id=p_product_id FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='P0002', MESSAGE='Catalogue product not found'; END IF;
    IF v_product.version<>p_expected_version THEN
        RAISE EXCEPTION USING ERRCODE='40001', MESSAGE='Catalogue product version changed';
    END IF;
    UPDATE platform.catalog_products
    SET display_name=p_display_name,description=p_description,display_order=p_display_order
    WHERE id=p_product_id RETURNING version INTO v_version;
    PERFORM platform.record_catalog_operation(p_account,'CATALOG_PRODUCT_UPDATED',
        'PRODUCT',p_product_id,'UPDATE_METADATA',v_version,NULL,p_correlation);
    RETURN v_version;
END;
$$;

CREATE FUNCTION platform.catalog_update_draft_version(
    p_session uuid,p_account uuid,p_binding_digest text,p_hostname text,p_version_id uuid,
    p_expected_revision integer,p_price_minor_units bigint,p_currency_code text,p_billing_period_days integer,
    p_employee_limit bigint,p_employee_unlimited boolean,p_storage_limit_bytes bigint,
    p_storage_unlimited boolean,p_support_tier_code text,p_features jsonb,p_correlation uuid)
RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_version platform.catalog_plan_versions%ROWTYPE; v_item jsonb; v_feature platform.catalog_features%ROWTYPE;
    v_enabled boolean; v_quantity bigint; v_unlimited boolean; v_revision integer; v_seen text[] := ARRAY[]::text[];
BEGIN
    IF NOT platform.authorize_platform_session(p_session,p_account,p_binding_digest,p_hostname,'platform.catalog.manage') THEN
        PERFORM platform.record_security_audit(p_account,NULL,'AUTHORIZATION_DENIED','PERMISSION',
            'platform.catalog.manage','DENIED',p_correlation);
        RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Catalogue access denied';
    END IF;
    IF p_correlation IS NULL OR p_expected_revision IS NULL OR p_expected_revision<1
       OR p_price_minor_units<0 OR (p_price_minor_units IS NULL)<>(p_currency_code IS NULL)
       OR (p_currency_code IS NOT NULL AND p_currency_code !~ '^[A-Z]{3}$')
       OR (p_billing_period_days IS NOT NULL AND p_billing_period_days NOT BETWEEN 1 AND 3650)
       OR (p_employee_limit IS NOT NULL AND (p_employee_limit<0 OR p_employee_unlimited))
       OR (p_storage_limit_bytes IS NOT NULL AND (p_storage_limit_bytes<0 OR p_storage_unlimited))
       OR (p_support_tier_code IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM platform.catalog_support_tiers t WHERE t.code=p_support_tier_code AND t.enabled))
       OR p_features IS NULL OR pg_catalog.jsonb_typeof(p_features)<>'array'
       OR pg_catalog.jsonb_array_length(p_features)>128
    THEN RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Invalid catalogue draft configuration'; END IF;
    SELECT * INTO v_version FROM platform.catalog_plan_versions WHERE id=p_version_id FOR UPDATE;
    IF NOT FOUND OR v_version.state<>'DRAFT' THEN
        RAISE EXCEPTION USING ERRCODE='55000', MESSAGE='Only draft catalogue versions may be changed';
    END IF;
    IF v_version.revision<>p_expected_revision THEN
        RAISE EXCEPTION USING ERRCODE='40001', MESSAGE='Catalogue draft revision changed';
    END IF;
    UPDATE platform.catalog_plan_versions
    SET price_minor_units=p_price_minor_units,currency_code=p_currency_code,
        billing_period_days=p_billing_period_days,employee_limit=p_employee_limit,
        employee_unlimited=COALESCE(p_employee_unlimited,false),storage_limit_bytes=p_storage_limit_bytes,
        storage_unlimited=COALESCE(p_storage_unlimited,false),support_tier_code=p_support_tier_code,
        revision=revision+1,updated_at=pg_catalog.clock_timestamp()
    WHERE id=p_version_id RETURNING revision INTO v_revision;
    DELETE FROM platform.catalog_plan_features WHERE plan_version_id=p_version_id;
    FOR v_item IN SELECT value FROM pg_catalog.jsonb_array_elements(p_features) LOOP
        IF pg_catalog.jsonb_typeof(v_item)<>'object'
           OR (v_item-'featureCode'-'booleanValue'-'quantityValue'-'unlimited')<>'{}'::jsonb
           OR pg_catalog.jsonb_typeof(v_item->'featureCode')<>'string'
        THEN RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Invalid catalogue feature configuration'; END IF;
        SELECT * INTO v_feature FROM platform.catalog_features
        WHERE code=v_item->>'featureCode' FOR SHARE;
        IF NOT FOUND OR v_feature.implementation_status<>'IMPLEMENTED' THEN
            RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Unknown or unsupported catalogue feature'; END IF;
        IF v_feature.code=ANY(v_seen) THEN
            RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Duplicate catalogue feature'; END IF;
        v_seen := pg_catalog.array_append(v_seen,v_feature.code);
        IF v_feature.product_id IS NOT NULL AND v_feature.product_id<>(
            SELECT f.product_id FROM platform.catalog_plan_families f WHERE f.id=v_version.plan_family_id)
        THEN RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Catalogue feature is not supported for this product'; END IF;
        IF v_feature.value_type='BOOLEAN' THEN
            IF pg_catalog.jsonb_typeof(v_item->'booleanValue')<>'boolean'
               OR (v_item->'quantityValue' IS NOT NULL AND v_item->'quantityValue'<>'null'::jsonb)
               OR COALESCE((v_item->>'unlimited')::boolean,false)
            THEN RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Invalid boolean feature value'; END IF;
            v_enabled := (v_item->>'booleanValue')::boolean;
            v_quantity := NULL;
            v_unlimited := false;
        ELSE
            IF (v_item->'booleanValue' IS NOT NULL AND v_item->'booleanValue'<>'null'::jsonb)
               OR (v_item->'unlimited' IS NOT NULL AND pg_catalog.jsonb_typeof(v_item->'unlimited')<>'boolean')
            THEN RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Invalid quantity feature value'; END IF;
            v_enabled := NULL;
            v_quantity := CASE WHEN v_item->'quantityValue' IS NULL OR v_item->'quantityValue'='null'::jsonb
                THEN NULL ELSE (v_item->>'quantityValue')::bigint END;
            v_unlimited := COALESCE((v_item->>'unlimited')::boolean,false);
            IF (v_quantity IS NULL AND NOT v_unlimited)
               OR (v_quantity IS NOT NULL AND v_unlimited)
               OR (v_quantity IS NOT NULL AND (v_quantity<v_feature.minimum_value
                   OR (v_feature.maximum_value IS NOT NULL AND v_quantity>v_feature.maximum_value)))
            THEN RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Quantity feature is outside its supported range'; END IF;
        END IF;
        INSERT INTO platform.catalog_plan_features(plan_version_id,feature_id,boolean_value,quantity_value,unlimited)
        VALUES(p_version_id,v_feature.id,v_enabled,v_quantity,v_unlimited);
    END LOOP;
    PERFORM platform.record_catalog_operation(p_account,'CATALOG_PLAN_DRAFT_UPDATED',
        'PLAN_VERSION',p_version_id,'UPDATE_DRAFT',v_revision,NULL,p_correlation);
    RETURN v_revision;
END;
$$;

REVOKE ALL ON platform.catalog_products,platform.catalog_features,platform.catalog_support_tiers,
    platform.catalog_plan_families,platform.catalog_plan_versions,platform.catalog_plan_features,
    platform.catalog_operation_audit_details FROM PUBLIC,hich_runtime;
REVOKE ALL ON FUNCTION platform.record_catalog_operation(uuid,text,text,uuid,text,bigint,text,uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.guard_catalog_product_selection() FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.guard_catalog_plan_version_mutation() FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.guard_catalog_product_mutation() FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.guard_catalog_plan_feature_mutation() FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.reject_catalog_audit_mutation() FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.catalog_public_products(integer,integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.catalog_public_product(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.catalog_public_plans(text,integer,integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.catalog_admin_products(uuid,uuid,text,text,integer,integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.catalog_admin_plan_versions(uuid,uuid,text,text,text,integer,integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.catalog_create_draft_version(uuid,uuid,text,text,uuid,integer,text,uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.catalog_update_product_metadata(uuid,uuid,text,text,uuid,bigint,text,text,integer,uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.catalog_update_draft_version(uuid,uuid,text,text,uuid,integer,bigint,text,integer,bigint,boolean,bigint,boolean,text,jsonb,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.catalog_public_products(integer,integer) TO hich_runtime;
GRANT EXECUTE ON FUNCTION platform.catalog_public_product(text) TO hich_runtime;
GRANT EXECUTE ON FUNCTION platform.catalog_public_plans(text,integer,integer) TO hich_runtime;
GRANT EXECUTE ON FUNCTION platform.catalog_admin_products(uuid,uuid,text,text,integer,integer) TO hich_runtime;
GRANT EXECUTE ON FUNCTION platform.catalog_admin_plan_versions(uuid,uuid,text,text,text,integer,integer) TO hich_runtime;
GRANT EXECUTE ON FUNCTION platform.catalog_create_draft_version(uuid,uuid,text,text,uuid,integer,text,uuid) TO hich_runtime;
GRANT EXECUTE ON FUNCTION platform.catalog_update_product_metadata(uuid,uuid,text,text,uuid,bigint,text,text,integer,uuid) TO hich_runtime;
GRANT EXECUTE ON FUNCTION platform.catalog_update_draft_version(uuid,uuid,text,text,uuid,integer,bigint,text,integer,bigint,boolean,bigint,boolean,text,jsonb,uuid) TO hich_runtime;
