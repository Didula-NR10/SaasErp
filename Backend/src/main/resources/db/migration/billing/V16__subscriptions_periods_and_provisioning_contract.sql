-- Stage 05: immutable purchase grants. No tenant DDL or legacy-flag backfill.
ALTER TABLE billing.orders ADD COLUMN entitlement_snapshot jsonb;
ALTER TABLE billing.orders ADD CONSTRAINT billing_order_subscription_owner UNIQUE(id,company_id,product_id);
ALTER TABLE billing.payment_transactions ADD CONSTRAINT billing_transaction_order_unique UNIQUE(id,order_id);
CREATE TABLE billing.subscriptions (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), company_id uuid NOT NULL REFERENCES platform.auth_companies(id),
 product_id uuid NOT NULL REFERENCES platform.catalog_products(id), sequence bigint NOT NULL DEFAULT 0 CHECK(sequence>=0),
 ready_at timestamptz, UNIQUE(company_id,product_id), UNIQUE(id,company_id,product_id)
);
CREATE TABLE billing.subscription_periods (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),subscription_id uuid NOT NULL,
 company_id uuid NOT NULL,product_id uuid NOT NULL,order_id uuid NOT NULL UNIQUE,
 transaction_id uuid NOT NULL UNIQUE,plan_version_id uuid NOT NULL REFERENCES platform.catalog_plan_versions(id),
 sequence bigint NOT NULL CHECK(sequence>0),terms jsonb NOT NULL,
 state text NOT NULL CHECK(state IN ('PENDING_READINESS','ALLOCATED','REVIEW')),
 valid_from timestamptz,valid_until timestamptz,created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 UNIQUE(subscription_id,sequence),
 FOREIGN KEY(subscription_id,company_id,product_id) REFERENCES billing.subscriptions(id,company_id,product_id),
 FOREIGN KEY(order_id,company_id,product_id) REFERENCES billing.orders(id,company_id,product_id),
 FOREIGN KEY(transaction_id,order_id) REFERENCES billing.payment_transactions(id,order_id),
 CHECK((state='ALLOCATED' AND valid_from IS NOT NULL AND valid_until IS NOT NULL
    AND valid_until-valid_from=interval '720 hours')
   OR(state<>'ALLOCATED' AND valid_from IS NULL AND valid_until IS NULL))
);
CREATE INDEX subscription_current_period ON billing.subscription_periods(company_id,product_id,valid_from,valid_until) WHERE state='ALLOCATED';
CREATE TABLE billing.provisioning_outbox (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),subscription_id uuid NOT NULL UNIQUE REFERENCES billing.subscriptions(id),
 schema_version integer NOT NULL DEFAULT 1 CHECK(schema_version=1),
 state text NOT NULL DEFAULT 'PENDING' CHECK(state IN ('PENDING','PROCESSING','RETRY','ACKNOWLEDGED','DEAD_LETTER')),
 attempts integer NOT NULL DEFAULT 0 CHECK(attempts BETWEEN 0 AND 5),next_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 lease_token uuid,lease_until timestamptz,ack_token uuid,
 CHECK((state='PROCESSING' AND lease_token IS NOT NULL AND lease_until IS NOT NULL)
    OR(state<>'PROCESSING' AND lease_token IS NULL AND lease_until IS NULL))
);
REVOKE ALL ON billing.subscriptions,billing.subscription_periods,billing.provisioning_outbox FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;

CREATE FUNCTION billing.valid_entitlement_terms(p_terms jsonb) RETURNS boolean
LANGUAGE plpgsql IMMUTABLE SET search_path=pg_catalog AS $$
DECLARE f jsonb;
BEGIN
 IF p_terms IS NULL OR jsonb_typeof(p_terms)<>'object' OR jsonb_typeof(p_terms->'features') IS DISTINCT FROM 'array'
 OR jsonb_array_length(p_terms->'features')>100
 OR jsonb_typeof(p_terms->'employeeUnlimited') IS DISTINCT FROM 'boolean'
 OR jsonb_typeof(p_terms->'storageUnlimited') IS DISTINCT FROM 'boolean'
 OR COALESCE(p_terms->>'supportTier','')='' THEN RETURN false; END IF;
 IF NOT(p_terms->>'employeeUnlimited')::boolean AND (jsonb_typeof(p_terms->'employeeLimit') IS DISTINCT FROM 'number'
  OR(p_terms->>'employeeLimit')::numeric<0 OR(p_terms->>'employeeLimit')::numeric<>trunc((p_terms->>'employeeLimit')::numeric)) THEN RETURN false; END IF;
 IF NOT(p_terms->>'storageUnlimited')::boolean AND (jsonb_typeof(p_terms->'storageLimitBytes') IS DISTINCT FROM 'number'
  OR(p_terms->>'storageLimitBytes')::numeric<0 OR(p_terms->>'storageLimitBytes')::numeric<>trunc((p_terms->>'storageLimitBytes')::numeric)) THEN RETURN false; END IF;
 FOR f IN SELECT value FROM jsonb_array_elements(p_terms->'features') LOOP
  IF COALESCE(f->>'code','') !~ '^[a-z][a-z0-9]*(\.[a-z][a-z0-9]*){1,5}$' THEN RETURN false; END IF;
  IF f->>'valueType'='BOOLEAN' THEN
   IF jsonb_typeof(f->'booleanValue') IS DISTINCT FROM 'boolean' THEN RETURN false; END IF;
  ELSIF f->>'valueType'='QUANTITY' THEN
   IF jsonb_typeof(f->'unlimited') IS DISTINCT FROM 'boolean' THEN RETURN false; END IF;
   IF NOT(f->>'unlimited')::boolean AND(jsonb_typeof(f->'quantityValue') IS DISTINCT FROM 'number'
    OR(f->>'quantityValue')::numeric<0 OR(f->>'quantityValue')::numeric<>trunc((f->>'quantityValue')::numeric)) THEN RETURN false; END IF;
  ELSE RETURN false; END IF;
 END LOOP;
 RETURN (SELECT count(*)=count(DISTINCT value->>'code') FROM jsonb_array_elements(p_terms->'features'));
END;$$;

CREATE FUNCTION billing.guard_subscription_purchase() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE old_terms jsonb;
BEGIN
 IF TG_OP='UPDATE' THEN
  IF NEW.entitlement_snapshot IS DISTINCT FROM OLD.entitlement_snapshot THEN
   RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Purchased entitlement terms are immutable'; END IF;
  RETURN NEW;
 END IF;
 IF NEW.entitlement_snapshot IS NULL THEN
  SELECT jsonb_build_object('employeeLimit',v.employee_limit,'employeeUnlimited',v.employee_unlimited,
   'storageLimitBytes',v.storage_limit_bytes,'storageUnlimited',v.storage_unlimited,'supportTier',v.support_tier_code,
   'features',NEW.feature_snapshot) INTO NEW.entitlement_snapshot
  FROM platform.catalog_plan_versions v WHERE v.id=NEW.plan_version_id AND v.state IN ('PUBLISHED','RETIRED');
 END IF;
 PERFORM pg_advisory_xact_lock(hashtextextended('SUBSCRIPTION|'||NEW.company_id||'|'||NEW.product_id,0));
 SELECT p.terms INTO old_terms FROM billing.subscription_periods p
 WHERE p.company_id=NEW.company_id AND p.product_id=NEW.product_id AND p.state<>'REVIEW'
 ORDER BY p.sequence DESC LIMIT 1;
 -- There is no trusted usage contract yet for reduced limits. Undefined changes fail before payment.
 IF FOUND AND old_terms IS DISTINCT FROM NEW.entitlement_snapshot THEN
  RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Plan change compatibility is not established'; END IF;
 RETURN NEW;
END;$$;
CREATE TRIGGER billing_order_entitlement_terms BEFORE INSERT OR UPDATE OF entitlement_snapshot ON billing.orders
 FOR EACH ROW EXECUTE FUNCTION billing.guard_subscription_purchase();

CREATE FUNCTION billing.guard_paid_period() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
 IF TG_OP='DELETE' OR(to_jsonb(NEW)-'state'-'valid_from'-'valid_until') IS DISTINCT FROM(to_jsonb(OLD)-'state'-'valid_from'-'valid_until')
 OR OLD.state<>'PENDING_READINESS' OR NEW.state NOT IN ('ALLOCATED','REVIEW') THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Paid period evidence is immutable'; END IF;
 RETURN NEW;
END;$$;
CREATE TRIGGER billing_paid_period_immutable BEFORE UPDATE OR DELETE ON billing.subscription_periods
 FOR EACH ROW EXECUTE FUNCTION billing.guard_paid_period();

ALTER TABLE billing.financial_audit_details DROP CONSTRAINT financial_audit_details_operation_check;
ALTER TABLE billing.financial_audit_details ADD CONSTRAINT financial_audit_details_operation_check CHECK(operation IN(
 'CREATE_ORDER','CANCEL_ORDER','EXPIRE_ORDER','CREATE_PAYMENT_ATTEMPT','CHECKOUT_RESULT','APPLY_PAYMENT_EVENT',
 'PAYMENT_EVENT_RECONCILE','PAYMENT_EVENT_CONFLICT','ALLOCATE_SUBSCRIPTION','ACTIVATE_SUBSCRIPTION','SUBSCRIPTION_REVIEW'));

CREATE FUNCTION billing.subscription_audit(p_period uuid,p_operation text,p_before text,p_reason text,p_correlation uuid)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE p billing.subscription_periods%ROWTYPE;o billing.orders%ROWTYPE;v_audit uuid;
BEGIN
 SELECT * INTO STRICT p FROM billing.subscription_periods WHERE id=p_period;
 SELECT * INTO STRICT o FROM billing.orders WHERE id=p.order_id;
 v_audit:=platform.record_subscription_audit(o.account_id,o.company_id,p.id,p_operation,p_correlation);
 INSERT INTO billing.financial_audit_details(security_audit_event_id,order_id,company_id,account_id,operation,previous_state,resulting_state,reason_code)
 VALUES(v_audit,o.id,o.company_id,o.account_id,p_operation,p_before,p.state,p_reason);
END;$$;

CREATE FUNCTION billing.allocate_subscription_order(p_order uuid,p_correlation uuid) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE o billing.orders%ROWTYPE;s billing.subscriptions%ROWTYPE;t billing.payment_transactions%ROWTYPE;
 p billing.subscription_periods%ROWTYPE;v_id uuid:=gen_random_uuid();v_state text;v_start timestamptz;v_previous jsonb;
BEGIN
 IF p_order IS NULL OR p_correlation IS NULL THEN RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid subscription allocation'; END IF;
 SELECT * INTO o FROM billing.orders WHERE id=p_order;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Billing order unavailable'; END IF;
 PERFORM pg_advisory_xact_lock(hashtextextended('SUBSCRIPTION|'||o.company_id||'|'||o.product_id,0));
 SELECT * INTO o FROM billing.orders WHERE id=p_order FOR UPDATE;
 SELECT id INTO v_id FROM billing.subscription_periods WHERE order_id=p_order;
 IF FOUND THEN RETURN v_id; END IF;
 v_id:=gen_random_uuid();
 IF o.state<>'PAYMENT_VERIFIED' THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Independently verified payment required'; END IF;
 IF(SELECT count(*) FROM billing.payment_transactions WHERE order_id=o.id)<>1 THEN
  RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Unique payment ownership required'; END IF;
 SELECT * INTO t FROM billing.payment_transactions WHERE order_id=o.id;
 IF t.provider_code<>'PAYHERE' OR t.provider_environment<>'SANDBOX' OR t.verification_method<>'PAYHERE_RETRIEVAL'
 OR t.amount<>o.amount OR t.currency<>o.currency THEN
  RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Payment source is ineligible'; END IF;
 INSERT INTO billing.subscriptions(company_id,product_id) VALUES(o.company_id,o.product_id) ON CONFLICT DO NOTHING;
 SELECT * INTO s FROM billing.subscriptions WHERE company_id=o.company_id AND product_id=o.product_id FOR UPDATE;
 SELECT terms INTO v_previous FROM billing.subscription_periods WHERE subscription_id=s.id AND state<>'REVIEW' ORDER BY sequence DESC LIMIT 1;
 v_state:=CASE WHEN NOT billing.valid_entitlement_terms(o.entitlement_snapshot)
   OR(v_previous IS NOT NULL AND v_previous IS DISTINCT FROM o.entitlement_snapshot) THEN 'REVIEW'
   WHEN s.ready_at IS NULL THEN 'PENDING_READINESS' ELSE 'ALLOCATED' END;
 IF v_state='ALLOCATED' THEN
  SELECT greatest(clock_timestamp(),COALESCE(max(valid_until),clock_timestamp())) INTO v_start
   FROM billing.subscription_periods WHERE subscription_id=s.id AND state='ALLOCATED';
 END IF;
 UPDATE billing.subscriptions SET sequence=sequence+1 WHERE id=s.id RETURNING * INTO s;
 INSERT INTO billing.subscription_periods(id,subscription_id,company_id,product_id,order_id,transaction_id,plan_version_id,sequence,terms,state,valid_from,valid_until)
 VALUES(v_id,s.id,o.company_id,o.product_id,o.id,t.id,o.plan_version_id,s.sequence,COALESCE(o.entitlement_snapshot,'{}'),v_state,
 v_start,CASE WHEN v_start IS NULL THEN NULL ELSE v_start+interval '720 hours' END);
 IF v_state='PENDING_READINESS' THEN
  INSERT INTO billing.provisioning_outbox(subscription_id) VALUES(s.id) ON CONFLICT DO NOTHING;
 END IF;
 PERFORM billing.subscription_audit(v_id,CASE WHEN v_state='REVIEW' THEN 'SUBSCRIPTION_REVIEW' ELSE 'ALLOCATE_SUBSCRIPTION' END,NULL,
 CASE WHEN v_state='REVIEW' THEN 'UNRESOLVED_PLAN_COMPATIBILITY' ELSE 'VERIFIED_PAYMENT_ALLOCATION' END,p_correlation);
 RETURN v_id;
END;$$;

CREATE FUNCTION billing.allocate_owned_subscription(p_session uuid,p_account uuid,p_company uuid,p_host text,p_order uuid,p_correlation uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF NOT platform.authorize_company_session(p_session,p_account,p_company,p_host,'company.billing.purchase') THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Subscription allocation denied'; END IF;
 IF NOT EXISTS(SELECT 1 FROM billing.orders WHERE id=p_order AND company_id=p_company AND account_id=p_account) THEN
  RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Billing order unavailable'; END IF;
 RETURN billing.allocate_subscription_order(p_order,p_correlation);
END;$$;

-- Phase 07 consumer functions are intentionally NOT executable by ordinary runtime roles.
CREATE FUNCTION billing.claim_provisioning_event(p_event uuid) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE e billing.provisioning_outbox%ROWTYPE;v_now timestamptz;
BEGIN
 SELECT * INTO e FROM billing.provisioning_outbox WHERE id=p_event FOR UPDATE;
 v_now:=clock_timestamp();
 IF NOT FOUND OR e.state IN ('ACKNOWLEDGED','DEAD_LETTER') OR e.next_at>v_now
 OR(e.state='PROCESSING' AND e.lease_until>v_now) THEN RETURN NULL; END IF;
 IF e.attempts>=5 THEN
  UPDATE billing.provisioning_outbox SET state='DEAD_LETTER',lease_token=NULL,lease_until=NULL WHERE id=p_event;RETURN NULL; END IF;
 UPDATE billing.provisioning_outbox SET state='PROCESSING',attempts=attempts+1,lease_token=gen_random_uuid(),lease_until=v_now+interval '45 seconds'
 WHERE id=p_event RETURNING lease_token INTO e.lease_token;RETURN e.lease_token;
END;$$;

CREATE FUNCTION billing.acknowledge_provisioning_readiness(p_event uuid,p_token uuid,p_ready boolean,p_correlation uuid)
RETURNS text LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE e billing.provisioning_outbox%ROWTYPE;s billing.subscriptions%ROWTYPE;p billing.subscription_periods%ROWTYPE;
 o billing.orders%ROWTYPE;v_start timestamptz;v_now timestamptz;v_activated boolean:=false;
BEGIN
 IF p_event IS NULL OR p_token IS NULL OR p_ready IS NULL OR p_correlation IS NULL THEN
  RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid readiness acknowledgement'; END IF;
 SELECT * INTO e FROM billing.provisioning_outbox WHERE id=p_event FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Provisioning event unavailable'; END IF;
 IF e.state='ACKNOWLEDGED' AND e.ack_token=p_token AND p_ready THEN RETURN 'ACKNOWLEDGED'; END IF;
 IF e.state<>'PROCESSING' OR e.lease_token<>p_token OR e.lease_until<=clock_timestamp() THEN
  RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Stale provisioning acknowledgement'; END IF;
 IF NOT p_ready THEN
  UPDATE billing.provisioning_outbox SET state=CASE WHEN attempts>=5 THEN 'DEAD_LETTER' ELSE 'RETRY' END,
   next_at=clock_timestamp()+(10*power(2,attempts-1))*interval '1 second',lease_token=NULL,lease_until=NULL WHERE id=p_event;
  RETURN 'RETRY';
 END IF;
 SELECT * INTO s FROM billing.subscriptions WHERE id=e.subscription_id FOR UPDATE;
 v_now:=clock_timestamp();
 IF e.lease_until<=v_now OR NOT EXISTS(SELECT 1 FROM platform.auth_companies WHERE id=s.company_id AND status='ACTIVE') THEN
  RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Company is not ready for activation'; END IF;
 SELECT greatest(v_now,COALESCE(max(valid_until),v_now)) INTO v_start FROM billing.subscription_periods WHERE subscription_id=s.id AND state='ALLOCATED';
 FOR p IN SELECT * FROM billing.subscription_periods WHERE subscription_id=s.id AND state='PENDING_READINESS' ORDER BY sequence FOR UPDATE LOOP
  SELECT * INTO o FROM billing.orders WHERE id=p.order_id FOR UPDATE;
  IF o.state<>'PAYMENT_VERIFIED' OR NOT EXISTS(SELECT 1 FROM platform.accounts a JOIN platform.company_memberships m ON m.account_id=a.id
   WHERE a.id=o.account_id AND a.status='ACTIVE' AND a.email_verified AND m.company_id=o.company_id AND m.membership_status='ACTIVE') THEN
   UPDATE billing.subscription_periods SET state='REVIEW' WHERE id=p.id;
   PERFORM billing.subscription_audit(p.id,'SUBSCRIPTION_REVIEW','PENDING_READINESS','ACTIVATION_AUTHORITY_CHANGED',p_correlation);
  ELSE
   UPDATE billing.subscription_periods SET state='ALLOCATED',valid_from=v_start,valid_until=v_start+interval '720 hours' WHERE id=p.id;
   PERFORM billing.subscription_audit(p.id,'ACTIVATE_SUBSCRIPTION','PENDING_READINESS','TRUSTED_PROVISIONING_READY',p_correlation);
   v_start:=v_start+interval '720 hours';v_activated:=true;
  END IF;
 END LOOP;
 IF v_activated THEN UPDATE billing.subscriptions SET ready_at=COALESCE(ready_at,v_now) WHERE id=s.id; END IF;
 UPDATE billing.provisioning_outbox SET state='ACKNOWLEDGED',ack_token=p_token,lease_token=NULL,lease_until=NULL WHERE id=p_event;
 RETURN 'ACKNOWLEDGED';
END;$$;

CREATE FUNCTION billing.owned_subscription_status(p_session uuid,p_account uuid,p_company uuid,p_host text,p_order uuid)
RETURNS TABLE(period_id uuid,product_code text,plan_version_id uuid,period_state text,valid_from timestamptz,valid_until timestamptz)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF NOT platform.authorize_company_session(p_session,p_account,p_company,p_host,'company.billing.read') THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Subscription status denied'; END IF;
 RETURN QUERY SELECT p.id,o.product_code::text,p.plan_version_id,
 CASE WHEN p.state='ALLOCATED' AND p.valid_until<=clock_timestamp() THEN 'EXPIRED'
      WHEN p.state='ALLOCATED' AND p.valid_from>clock_timestamp() THEN 'SCHEDULED' ELSE p.state END,
 p.valid_from,p.valid_until FROM billing.subscription_periods p JOIN billing.orders o ON o.id=p.order_id
 WHERE o.id=p_order AND o.account_id=p_account AND o.company_id=p_company;
END;$$;

CREATE FUNCTION billing.check_plan_entitlement(p_session uuid,p_account uuid,p_company uuid,p_host text,p_permission text,p_product text,p_feature text,p_requested bigint)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE f jsonb;v_terms jsonb;
BEGIN
 IF p_requested IS NULL OR p_requested<0 OR p_product IS NULL OR p_feature IS NULL
 OR NOT platform.authorize_company_session(p_session,p_account,p_company,p_host,p_permission) THEN RETURN false; END IF;
 SELECT p.terms INTO v_terms FROM billing.subscription_periods p JOIN platform.catalog_products c ON c.id=p.product_id
 WHERE p.company_id=p_company AND c.code=p_product AND p.state='ALLOCATED'
 AND p.valid_from<=clock_timestamp() AND clock_timestamp()<p.valid_until ORDER BY p.sequence DESC LIMIT 1;
 IF NOT FOUND THEN RETURN false; END IF;
 SELECT value INTO f FROM jsonb_array_elements(v_terms->'features') WHERE value->>'code'=p_feature;
 IF NOT FOUND THEN RETURN false; END IF;
 IF f->>'valueType'='BOOLEAN' THEN RETURN (f->>'booleanValue')::boolean AND p_requested<=1; END IF;
 IF f->>'valueType'='QUANTITY' THEN RETURN(f->>'unlimited')::boolean OR p_requested<=(f->>'quantityValue')::bigint; END IF;
 RETURN false;
END;$$;
REVOKE ALL ON FUNCTION billing.valid_entitlement_terms(jsonb),billing.guard_subscription_purchase(),billing.guard_paid_period(),
 billing.subscription_audit(uuid,text,text,text,uuid),billing.allocate_subscription_order(uuid,uuid),
 billing.allocate_owned_subscription(uuid,uuid,uuid,text,uuid,uuid),billing.claim_provisioning_event(uuid),
 billing.acknowledge_provisioning_readiness(uuid,uuid,boolean,uuid),billing.owned_subscription_status(uuid,uuid,uuid,text,uuid),
 billing.check_plan_entitlement(uuid,uuid,uuid,text,text,text,text,bigint) FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
GRANT EXECUTE ON FUNCTION billing.allocate_owned_subscription(uuid,uuid,uuid,text,uuid,uuid) TO hich_runtime_dev,hich_runtime_test;
GRANT EXECUTE ON FUNCTION billing.owned_subscription_status(uuid,uuid,uuid,text,uuid),
 billing.check_plan_entitlement(uuid,uuid,uuid,text,text,text,text,bigint) TO hich_runtime;
