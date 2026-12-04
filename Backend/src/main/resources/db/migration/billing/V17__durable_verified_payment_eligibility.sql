-- Preserve prior migration checksums; support repeatable eligibility generations.
ALTER TABLE billing.provisioning_outbox DROP CONSTRAINT provisioning_outbox_subscription_id_key;
CREATE UNIQUE INDEX provisioning_one_pending_generation ON billing.provisioning_outbox(subscription_id)
 WHERE state IN ('PENDING','PROCESSING','RETRY');

CREATE OR REPLACE FUNCTION billing.allocate_subscription_order(p_order uuid,p_correlation uuid) RETURNS uuid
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
  INSERT INTO billing.provisioning_outbox(subscription_id) VALUES(s.id) ON CONFLICT(subscription_id) WHERE state IN ('PENDING','PROCESSING','RETRY') DO NOTHING;
 END IF;
 PERFORM billing.subscription_audit(v_id,CASE WHEN v_state='REVIEW' THEN 'SUBSCRIPTION_REVIEW' ELSE 'ALLOCATE_SUBSCRIPTION' END,NULL,
 CASE WHEN v_state='REVIEW' THEN 'UNRESOLVED_PLAN_COMPATIBILITY' ELSE 'VERIFIED_PAYMENT_ALLOCATION' END,p_correlation);
 RETURN v_id;
END;$$;

CREATE FUNCTION billing.allocate_verified_order_trigger() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF NEW.state='PAYMENT_VERIFIED' AND OLD.state IS DISTINCT FROM NEW.state THEN
  PERFORM billing.allocate_subscription_order(NEW.id,gen_random_uuid());
 END IF;
 RETURN NEW;
END;$$;
CREATE TRIGGER billing_verified_subscription AFTER UPDATE OF state ON billing.orders
 FOR EACH ROW EXECUTE FUNCTION billing.allocate_verified_order_trigger();

CREATE FUNCTION billing.pending_provisioning_events(p_limit integer)
RETURNS TABLE(event_id uuid,schema_version integer,subscription_id uuid,company_id uuid,product_code text)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF p_limit IS NULL OR p_limit<1 OR p_limit>25 THEN
  RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid provisioning batch'; END IF;
 RETURN QUERY SELECT e.id,e.schema_version,s.id,s.company_id,p.code::text
 FROM billing.provisioning_outbox e JOIN billing.subscriptions s ON s.id=e.subscription_id
 JOIN platform.catalog_products p ON p.id=s.product_id
 WHERE ((e.state IN ('PENDING','RETRY') AND e.next_at<=clock_timestamp())
  OR(e.state='PROCESSING' AND e.lease_until<=clock_timestamp()))
 ORDER BY e.next_at,e.id LIMIT p_limit;
END;$$;
REVOKE ALL ON FUNCTION billing.allocate_verified_order_trigger(),billing.pending_provisioning_events(integer)
 FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
