-- Stage 02E: separate eligibility, leased provisioning, persisted resource readiness,
-- and paid subscription activation. Activation never depends on p_ready alone.
ALTER TABLE billing.provisioning_outbox
    ADD CONSTRAINT provisioning_outbox_event_subscription_unique UNIQUE(id,subscription_id);

CREATE TABLE billing.provisioning_readiness_evidence (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id uuid NOT NULL,
    subscription_id uuid NOT NULL,
    company_id uuid NOT NULL,
    product_id uuid NOT NULL,
    generation uuid NOT NULL,
    resource_digest char(64),
    migration_digest char(64),
    state text NOT NULL CHECK(state IN ('PENDING','READY','FAILED','QUARANTINED')),
    correlation_id uuid NOT NULL,
    recorded_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE(event_id),
    FOREIGN KEY(event_id,subscription_id) REFERENCES billing.provisioning_outbox(id,subscription_id),
    FOREIGN KEY(subscription_id,company_id,product_id)
        REFERENCES billing.subscriptions(id,company_id,product_id),
    CHECK((state='READY' AND resource_digest ~ '^[0-9a-f]{64}$'
                        AND migration_digest ~ '^[0-9a-f]{64}$')
       OR(state<> 'READY')),
    CHECK((state='PENDING' AND resource_digest IS NULL AND migration_digest IS NULL)
       OR state<> 'PENDING')
);
CREATE UNIQUE INDEX provisioning_one_ready_evidence
    ON billing.provisioning_readiness_evidence(subscription_id,generation)
    WHERE state='READY';

CREATE FUNCTION billing.guard_readiness_evidence_mutation() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
    IF TG_OP='DELETE'
       OR(NEW.event_id IS DISTINCT FROM OLD.event_id)
       OR(NEW.subscription_id IS DISTINCT FROM OLD.subscription_id)
       OR(NEW.company_id IS DISTINCT FROM OLD.company_id)
       OR(NEW.product_id IS DISTINCT FROM OLD.product_id)
       OR(NEW.generation IS DISTINCT FROM OLD.generation)
       OR(NEW.resource_digest IS DISTINCT FROM OLD.resource_digest)
       OR(NEW.migration_digest IS DISTINCT FROM OLD.migration_digest)
       OR(NEW.correlation_id IS DISTINCT FROM OLD.correlation_id)
       OR(NEW.recorded_at IS DISTINCT FROM OLD.recorded_at)
    THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Readiness evidence is immutable'; END IF;
    IF NEW.state='READY' AND OLD.state IS DISTINCT FROM 'PENDING' THEN
        RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Readiness state transition is not permitted';
    END IF;
    RETURN NEW;
END;$$;
CREATE TRIGGER billing_readiness_evidence_immutable
    BEFORE UPDATE OR DELETE ON billing.provisioning_readiness_evidence
    FOR EACH ROW EXECUTE FUNCTION billing.guard_readiness_evidence_mutation();

CREATE OR REPLACE FUNCTION billing.provisioning_eligibility(p_event uuid,p_token uuid) RETURNS boolean
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE e billing.provisioning_outbox%ROWTYPE;
        s billing.subscriptions%ROWTYPE;
        c platform.auth_companies%ROWTYPE;
        p platform.catalog_products%ROWTYPE;
        period billing.subscription_periods%ROWTYPE;
        o billing.orders%ROWTYPE;
        cp platform.company_profiles%ROWTYPE;
        a platform.accounts%ROWTYPE;
        m platform.company_memberships%ROWTYPE;
BEGIN
    IF p_event IS NULL OR p_token IS NULL THEN RETURN false; END IF;
    PERFORM pg_advisory_xact_lock(hashtextextended('PROVISIONING|'||p_event,0));
    SELECT * INTO e FROM billing.provisioning_outbox WHERE id=p_event FOR UPDATE;
    IF NOT FOUND OR e.state<>'PROCESSING' OR e.lease_token<>p_token OR e.lease_until<=clock_timestamp()
    THEN RETURN false; END IF;
    SELECT * INTO s FROM billing.subscriptions WHERE id=e.subscription_id FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;
    SELECT * INTO c FROM platform.auth_companies WHERE id=s.company_id FOR UPDATE;
    SELECT * INTO p FROM platform.catalog_products WHERE id=s.product_id FOR UPDATE;
    IF NOT FOUND OR c.status<>'ACTIVE' OR p.availability<>'AVAILABLE' OR NOT p.provisioning_supported
    THEN RETURN false; END IF;
    SELECT * INTO cp FROM platform.company_profiles cp
     WHERE cp.company_id=c.id AND cp.selected_product_id=p.id FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;
    SELECT period.* INTO period FROM billing.subscription_periods period
     WHERE period.subscription_id=s.id AND period.state='PENDING_READINESS'
       AND period.sequence=(SELECT max(sequence) FROM billing.subscription_periods
                            WHERE subscription_id=s.id)
     FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;
    SELECT * INTO o FROM billing.orders WHERE id=period.order_id FOR UPDATE;
    IF o.state<>'PAYMENT_VERIFIED' OR o.company_id<>s.company_id OR o.product_id<>s.product_id
       OR NOT EXISTS(SELECT 1 FROM billing.payment_transactions t
                     WHERE t.id=period.transaction_id AND t.order_id=o.id
                       AND t.provider_code='PAYHERE' AND t.provider_environment='SANDBOX'
                       AND t.verification_method='PAYHERE_RETRIEVAL'
                       AND t.provider_state='SUCCEEDED'
                       AND t.amount=o.amount AND t.currency=o.currency)
    THEN RETURN false; END IF;
    SELECT * INTO a FROM platform.accounts WHERE id=o.account_id FOR UPDATE;
    SELECT * INTO m FROM platform.company_memberships
     WHERE account_id=o.account_id AND company_id=c.id FOR UPDATE;
    IF NOT FOUND OR a.status<>'ACTIVE' OR NOT a.email_verified
       OR m.membership_status<>'ACTIVE' THEN RETURN false; END IF;
    RETURN true;
END;$$;

-- Persist the privileged worker's authoritative readiness evidence before any activation
-- is attempted. p_ready=false is recorded but never activates a paid period.
CREATE FUNCTION billing.record_provisioning_readiness(
 p_event uuid,p_token uuid,p_ready boolean,p_generation uuid,
 p_resource_digest text,p_migration_digest text,p_correlation uuid) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE e billing.provisioning_outbox%ROWTYPE;
        v_state text;
BEGIN
    IF p_event IS NULL OR p_token IS NULL OR p_ready IS NULL OR p_correlation IS NULL
       OR(p_ready AND(p_generation IS NULL OR p_resource_digest IS NULL OR p_migration_digest IS NULL))
    THEN RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid provisioning readiness evidence'; END IF;
    IF NOT billing.provisioning_eligibility(p_event,p_token)
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Provisioning eligibility is not established'; END IF;
    SELECT * INTO e FROM billing.provisioning_outbox WHERE id=p_event FOR UPDATE;
    IF EXISTS(SELECT 1 FROM billing.provisioning_readiness_evidence WHERE event_id=p_event)
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Provisioning readiness evidence is already established'; END IF;
    v_state:=CASE WHEN p_ready THEN 'READY' ELSE 'FAILED' END;
    INSERT INTO billing.provisioning_readiness_evidence(
        event_id,subscription_id,company_id,product_id,generation,
        resource_digest,migration_digest,state,correlation_id)
    SELECT e.id,e.subscription_id,s.company_id,s.product_id,
           p_generation,
           CASE WHEN p_ready THEN lower(p_resource_digest) ELSE NULL END,
           CASE WHEN p_ready THEN lower(p_migration_digest) ELSE NULL END,
           v_state,p_correlation
    FROM billing.subscriptions s
    WHERE s.id=e.subscription_id;
    RETURN v_state;
END;$$;

CREATE OR REPLACE FUNCTION billing.acknowledge_provisioning_readiness(
 p_event uuid,p_token uuid,p_ready boolean,p_correlation uuid) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE e billing.provisioning_outbox%ROWTYPE;
        s billing.subscriptions%ROWTYPE;
        c platform.auth_companies%ROWTYPE;
        p platform.catalog_products%ROWTYPE;
        period billing.subscription_periods%ROWTYPE;
        o billing.orders%ROWTYPE;
        evidence billing.provisioning_readiness_evidence%ROWTYPE;
        cp platform.company_profiles%ROWTYPE;
        a platform.accounts%ROWTYPE;
        m platform.company_memberships%ROWTYPE;
        plan platform.catalog_plan_versions%ROWTYPE;
        family platform.catalog_plan_families%ROWTYPE;
        v_start timestamptz;
        v_now timestamptz:=clock_timestamp();
        v_activated boolean:=false;
BEGIN
    IF p_event IS NULL OR p_token IS NULL OR p_ready IS NULL OR p_correlation IS NULL
    THEN RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid readiness acknowledgement'; END IF;
    PERFORM pg_advisory_xact_lock(hashtextextended('PROVISIONING|'||p_event,0));
    SELECT * INTO e FROM billing.provisioning_outbox WHERE id=p_event FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Provisioning event unavailable'; END IF;
    IF e.state='ACKNOWLEDGED' AND e.ack_token=p_token AND p_ready
    THEN RETURN 'ACKNOWLEDGED'; END IF;
    IF e.state<>'PROCESSING' OR e.lease_token<>p_token OR e.lease_until<=v_now
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Stale provisioning acknowledgement'; END IF;
    IF NOT p_ready THEN
        UPDATE billing.provisioning_outbox
           SET state=CASE WHEN attempts>=5 THEN 'DEAD_LETTER' ELSE 'RETRY' END,
               next_at=v_now+(10*power(2,attempts-1))*interval '1 second',
               lease_token=NULL,lease_until=NULL
         WHERE id=p_event;
        UPDATE billing.provisioning_readiness_evidence
           SET state='FAILED'
         WHERE event_id=p_event AND state='PENDING';
        RETURN 'RETRY';
    END IF;
    SELECT * INTO evidence FROM billing.provisioning_readiness_evidence
     WHERE event_id=p_event FOR UPDATE;
    IF NOT FOUND OR evidence.state<> 'READY'
       OR evidence.subscription_id<>e.subscription_id
       OR evidence.resource_digest IS NULL OR evidence.migration_digest IS NULL
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Authoritative readiness evidence is missing'; END IF;
    SELECT * INTO s FROM billing.subscriptions WHERE id=e.subscription_id FOR UPDATE;
    SELECT * INTO c FROM platform.auth_companies WHERE id=s.company_id FOR UPDATE;
    SELECT * INTO p FROM platform.catalog_products WHERE id=s.product_id FOR UPDATE;
    IF evidence.company_id<>c.id OR evidence.product_id<>p.id
       OR c.status<>'ACTIVE' OR p.availability<>'AVAILABLE' OR NOT p.provisioning_supported
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Purchased product or vertical eligibility changed'; END IF;
    SELECT * INTO cp FROM platform.company_profiles cp
     WHERE cp.company_id=c.id AND cp.selected_product_id=p.id FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Purchased vertical is no longer eligible'; END IF;
    SELECT period.* INTO period FROM billing.subscription_periods period
     WHERE period.subscription_id=s.id AND period.state='PENDING_READINESS'
       AND period.sequence=(SELECT max(sequence) FROM billing.subscription_periods
                            WHERE subscription_id=s.id)
     FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Stale or superseded readiness request'; END IF;
    IF(SELECT count(*) FROM billing.subscription_periods
       WHERE subscription_id=s.id AND state='PENDING_READINESS')<>1
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Competing readiness request'; END IF;
    SELECT * INTO o FROM billing.orders WHERE id=period.order_id FOR UPDATE;
    IF o.state<>'PAYMENT_VERIFIED' OR o.company_id<>c.id OR o.product_id<>p.id
       OR NOT EXISTS(SELECT 1 FROM billing.payment_transactions t
                     WHERE t.id=period.transaction_id AND t.order_id=o.id
                       AND t.provider_code='PAYHERE' AND t.provider_environment='SANDBOX'
                       AND t.verification_method='PAYHERE_RETRIEVAL'
                       AND t.provider_state='SUCCEEDED'
                       AND t.amount=o.amount AND t.currency=o.currency)
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Payment confirmation is stale or reversed'; END IF;
    SELECT * INTO a FROM platform.accounts WHERE id=o.account_id FOR UPDATE;
    SELECT * INTO m FROM platform.company_memberships
     WHERE account_id=o.account_id AND company_id=c.id FOR UPDATE;
    IF NOT FOUND OR a.status<>'ACTIVE' OR NOT a.email_verified
       OR m.membership_status<>'ACTIVE' THEN
        UPDATE billing.subscription_periods SET state='REVIEW' WHERE id=period.id;
        PERFORM billing.subscription_audit(period.id,'SUBSCRIPTION_REVIEW','PENDING_READINESS','ACTIVATION_AUTHORITY_CHANGED',p_correlation);
        UPDATE billing.provisioning_outbox SET state='ACKNOWLEDGED',ack_token=p_token,
               lease_token=NULL,lease_until=NULL WHERE id=p_event;
        RETURN 'ACKNOWLEDGED';
    END IF;
    SELECT * INTO plan FROM platform.catalog_plan_versions
     WHERE id=period.plan_version_id FOR UPDATE;
    IF NOT FOUND OR plan.state NOT IN ('PUBLISHED','RETIRED') THEN
        RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Purchased plan eligibility changed';
    END IF;
    SELECT * INTO family FROM platform.catalog_plan_families
     WHERE id=plan.plan_family_id FOR UPDATE;
    IF NOT FOUND OR family.product_id<>p.id OR family.availability<>'ACTIVE' THEN
        RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Purchased vertical plan changed';
    END IF;
    SELECT greatest(v_now,COALESCE(max(valid_until),v_now))
      INTO v_start FROM billing.subscription_periods
     WHERE subscription_id=s.id AND state='ALLOCATED';
    UPDATE billing.subscription_periods
       SET state='ALLOCATED',valid_from=v_start,valid_until=v_start+interval '720 hours'
     WHERE id=period.id;
    PERFORM billing.subscription_audit(period.id,'ACTIVATE_SUBSCRIPTION','PENDING_READINESS','TRUSTED_PROVISIONING_READY',p_correlation);
    UPDATE billing.subscriptions SET ready_at=COALESCE(ready_at,v_now) WHERE id=s.id;
    UPDATE billing.provisioning_outbox SET state='ACKNOWLEDGED',ack_token=p_token,
           lease_token=NULL,lease_until=NULL WHERE id=p_event;
    RETURN 'ACKNOWLEDGED';
END;$$;

REVOKE ALL ON TABLE billing.provisioning_readiness_evidence
FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
REVOKE ALL ON FUNCTION billing.guard_readiness_evidence_mutation(),
              billing.record_provisioning_readiness(uuid,uuid,boolean,uuid,text,text,uuid),
              billing.provisioning_eligibility(uuid,uuid),
              billing.acknowledge_provisioning_readiness(uuid,uuid,boolean,uuid)
FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
