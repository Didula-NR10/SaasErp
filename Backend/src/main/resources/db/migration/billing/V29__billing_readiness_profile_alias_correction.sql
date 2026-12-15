-- Stage 02E correction: remove PL/pgSQL/table alias ambiguity in the
-- eligibility and finalization functions, then preserve V28 replay semantics.
CREATE OR REPLACE FUNCTION billing.provisioning_eligibility(p_event uuid,p_token uuid) RETURNS boolean
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE e billing.provisioning_outbox%ROWTYPE;
        s billing.subscriptions%ROWTYPE;
        c platform.auth_companies%ROWTYPE;
        p platform.catalog_products%ROWTYPE;
        period billing.subscription_periods%ROWTYPE;
        o billing.orders%ROWTYPE;
        profile_row platform.company_profiles%ROWTYPE;
        account_row platform.accounts%ROWTYPE;
        membership_row platform.company_memberships%ROWTYPE;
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
    SELECT * INTO profile_row FROM platform.company_profiles
     WHERE company_id=c.id AND selected_product_id=p.id FOR UPDATE;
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
    SELECT * INTO account_row FROM platform.accounts WHERE id=o.account_id FOR UPDATE;
    SELECT * INTO membership_row FROM platform.company_memberships
     WHERE account_id=o.account_id AND company_id=c.id FOR UPDATE;
    IF NOT FOUND OR account_row.status<>'ACTIVE' OR NOT account_row.email_verified
       OR membership_row.membership_status<>'ACTIVE' THEN RETURN false; END IF;
    RETURN true;
END;$$;

CREATE OR REPLACE FUNCTION billing.record_provisioning_readiness(
 p_event uuid,p_token uuid,p_ready boolean,p_generation uuid,
 p_resource_digest text,p_migration_digest text,p_correlation uuid) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE e billing.provisioning_outbox%ROWTYPE;
        v_state text;
BEGIN
    IF p_event IS NULL OR p_token IS NULL OR p_ready IS NULL
       OR p_generation IS NULL OR p_correlation IS NULL
       OR(p_ready AND(p_resource_digest IS NULL OR p_migration_digest IS NULL))
    THEN RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid provisioning readiness evidence'; END IF;
    IF NOT billing.provisioning_eligibility(p_event,p_token)
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Provisioning eligibility is not established'; END IF;
    SELECT * INTO e FROM billing.provisioning_outbox WHERE id=p_event FOR UPDATE;
    IF e.state<>'PROCESSING' OR e.lease_token<>p_token OR e.lease_until<=clock_timestamp()
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Stale provisioning readiness claim'; END IF;
    IF EXISTS(SELECT 1 FROM billing.provisioning_readiness_evidence WHERE event_id=p_event)
       OR e.readiness_generation IS NOT NULL
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Provisioning readiness evidence is already established'; END IF;
    v_state:=CASE WHEN p_ready THEN 'READY' ELSE 'FAILED' END;
    INSERT INTO billing.provisioning_readiness_evidence(
        event_id,subscription_id,company_id,product_id,generation,
        resource_digest,migration_digest,state,correlation_id)
    SELECT e.id,e.subscription_id,s.company_id,s.product_id,p_generation,
           CASE WHEN p_ready THEN lower(p_resource_digest) ELSE NULL END,
           CASE WHEN p_ready THEN lower(p_migration_digest) ELSE NULL END,
           v_state,p_correlation
    FROM billing.subscriptions s WHERE s.id=e.subscription_id;
    UPDATE billing.provisioning_outbox SET readiness_generation=p_generation WHERE id=p_event;
    RETURN v_state;
END;$$;

CREATE OR REPLACE FUNCTION billing.acknowledge_provisioning_readiness(
 p_event uuid,p_token uuid,p_ready boolean,p_correlation uuid) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE e billing.provisioning_outbox%ROWTYPE;
        evidence billing.provisioning_readiness_evidence%ROWTYPE;
        s billing.subscriptions%ROWTYPE;
        c platform.auth_companies%ROWTYPE;
        p platform.catalog_products%ROWTYPE;
        period billing.subscription_periods%ROWTYPE;
        o billing.orders%ROWTYPE;
        profile_row platform.company_profiles%ROWTYPE;
        account_row platform.accounts%ROWTYPE;
        membership_row platform.company_memberships%ROWTYPE;
        plan_row platform.catalog_plan_versions%ROWTYPE;
        family_row platform.catalog_plan_families%ROWTYPE;
        v_start timestamptz;
        v_now timestamptz:=clock_timestamp();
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
    SELECT * INTO evidence FROM billing.provisioning_readiness_evidence WHERE event_id=p_event FOR UPDATE;
    IF NOT p_ready THEN
        IF FOUND AND evidence.state='READY'
        THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Ready evidence cannot become a retry'; END IF;
        UPDATE billing.provisioning_outbox
           SET state=CASE WHEN attempts>=5 THEN 'DEAD_LETTER' ELSE 'RETRY' END,
               next_at=v_now+(10*power(2,attempts-1))*interval '1 second',
               lease_token=NULL,lease_until=NULL,readiness_generation=NULL
         WHERE id=p_event;
        UPDATE billing.provisioning_readiness_evidence SET state='FAILED'
         WHERE event_id=p_event AND state='FAILED';
        RETURN 'RETRY';
    END IF;
    IF NOT FOUND OR evidence.state<> 'READY'
       OR evidence.subscription_id<>e.subscription_id
       OR evidence.generation IS DISTINCT FROM e.readiness_generation
       OR evidence.resource_digest IS NULL OR evidence.migration_digest IS NULL
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Authoritative readiness evidence is missing or stale'; END IF;
    SELECT * INTO s FROM billing.subscriptions WHERE id=e.subscription_id FOR UPDATE;
    SELECT * INTO c FROM platform.auth_companies WHERE id=s.company_id FOR UPDATE;
    SELECT * INTO p FROM platform.catalog_products WHERE id=s.product_id FOR UPDATE;
    IF NOT FOUND OR evidence.company_id<>c.id OR evidence.product_id<>p.id
       OR c.status<>'ACTIVE' OR p.availability<>'AVAILABLE' OR NOT p.provisioning_supported
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Purchased product or vertical eligibility changed'; END IF;
    SELECT * INTO profile_row FROM platform.company_profiles
     WHERE company_id=c.id AND selected_product_id=p.id FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Purchased vertical is no longer eligible'; END IF;
    SELECT period.* INTO period FROM billing.subscription_periods period
     WHERE period.subscription_id=s.id AND period.state='PENDING_READINESS'
       AND period.sequence=(SELECT max(sequence) FROM billing.subscription_periods WHERE subscription_id=s.id)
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
    SELECT * INTO account_row FROM platform.accounts WHERE id=o.account_id FOR UPDATE;
    SELECT * INTO membership_row FROM platform.company_memberships
     WHERE account_id=o.account_id AND company_id=c.id FOR UPDATE;
    IF NOT FOUND OR account_row.status<>'ACTIVE' OR NOT account_row.email_verified
       OR membership_row.membership_status<>'ACTIVE' THEN
        UPDATE billing.subscription_periods SET state='REVIEW' WHERE id=period.id;
        PERFORM billing.subscription_audit(period.id,'SUBSCRIPTION_REVIEW','PENDING_READINESS','ACTIVATION_AUTHORITY_CHANGED',p_correlation);
        UPDATE billing.provisioning_outbox SET state='ACKNOWLEDGED',ack_token=p_token,
               lease_token=NULL,lease_until=NULL,readiness_generation=evidence.generation
         WHERE id=p_event;
        RETURN 'ACKNOWLEDGED';
    END IF;
    SELECT * INTO plan_row FROM platform.catalog_plan_versions WHERE id=period.plan_version_id FOR UPDATE;
    IF NOT FOUND OR plan_row.state NOT IN ('PUBLISHED','RETIRED') THEN
        RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Purchased plan eligibility changed';
    END IF;
    SELECT * INTO family_row FROM platform.catalog_plan_families WHERE id=plan_row.plan_family_id FOR UPDATE;
    IF NOT FOUND OR family_row.product_id<>p.id OR family_row.availability<>'ACTIVE' THEN
        RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Purchased vertical plan changed';
    END IF;
    SELECT greatest(v_now,COALESCE(max(valid_until),v_now)) INTO v_start
      FROM billing.subscription_periods WHERE subscription_id=s.id AND state='ALLOCATED';
    UPDATE billing.subscription_periods SET state='ALLOCATED',
           valid_from=v_start,valid_until=v_start+interval '720 hours' WHERE id=period.id;
    PERFORM billing.subscription_audit(period.id,'ACTIVATE_SUBSCRIPTION','PENDING_READINESS','TRUSTED_PROVISIONING_READY',p_correlation);
    UPDATE billing.subscriptions SET ready_at=COALESCE(ready_at,v_now) WHERE id=s.id;
    UPDATE billing.provisioning_outbox SET state='ACKNOWLEDGED',ack_token=p_token,
           lease_token=NULL,lease_until=NULL,readiness_generation=evidence.generation
     WHERE id=p_event;
    RETURN 'ACKNOWLEDGED';
END;$$;

REVOKE ALL ON FUNCTION billing.provisioning_eligibility(uuid,uuid),
              billing.record_provisioning_readiness(uuid,uuid,boolean,uuid,text,text,uuid),
              billing.acknowledge_provisioning_readiness(uuid,uuid,boolean,uuid)
FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
