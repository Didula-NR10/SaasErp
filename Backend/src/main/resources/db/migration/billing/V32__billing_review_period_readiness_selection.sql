-- Stage 02E recovery: a reviewed purchase cannot supersede an eligible paid period.
-- Keep pending/allocated generations authoritative; preserve the reviewed purchase
-- and its immutable payment evidence. V26-V31 remain unchanged.
CREATE OR REPLACE FUNCTION billing.provisioning_eligibility(p_event uuid,p_token uuid) RETURNS boolean
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE event_row billing.provisioning_outbox%ROWTYPE;
        subscription_row billing.subscriptions%ROWTYPE;
        company_row platform.auth_companies%ROWTYPE;
        product_row platform.catalog_products%ROWTYPE;
        period_row billing.subscription_periods%ROWTYPE;
        order_row billing.orders%ROWTYPE;
        profile_row platform.company_profiles%ROWTYPE;
        account_row platform.accounts%ROWTYPE;
        membership_row platform.company_memberships%ROWTYPE;
        plan_row platform.catalog_plan_versions%ROWTYPE;
        family_row platform.catalog_plan_families%ROWTYPE;
BEGIN
    IF p_event IS NULL OR p_token IS NULL THEN RETURN false; END IF;
    PERFORM pg_advisory_xact_lock(hashtextextended('PROVISIONING|'||p_event,0));
    SELECT * INTO event_row FROM billing.provisioning_outbox WHERE id=p_event FOR UPDATE;
    IF NOT FOUND OR event_row.state<>'PROCESSING' OR event_row.lease_token<>p_token OR event_row.lease_until<=clock_timestamp()
    THEN RETURN false; END IF;
    SELECT * INTO subscription_row FROM billing.subscriptions WHERE id=event_row.subscription_id FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;
    SELECT * INTO company_row FROM platform.auth_companies WHERE id=subscription_row.company_id FOR UPDATE;
    SELECT * INTO product_row FROM platform.catalog_products WHERE id=subscription_row.product_id FOR UPDATE;
    IF NOT FOUND OR company_row.status<>'ACTIVE' OR product_row.availability<>'AVAILABLE' OR NOT product_row.provisioning_supported
    THEN RETURN false; END IF;
    SELECT * INTO profile_row FROM platform.company_profiles
     WHERE company_id=company_row.id AND selected_product_id=product_row.id FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;
    SELECT period_row_src.* INTO period_row FROM billing.subscription_periods period_row_src
     WHERE period_row_src.subscription_id=subscription_row.id AND period_row_src.state='PENDING_READINESS'
       AND period_row_src.sequence=(SELECT max(inner_period.sequence) FROM billing.subscription_periods inner_period
                                    WHERE inner_period.subscription_id=subscription_row.id AND inner_period.state<>'REVIEW')
     FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;
    SELECT * INTO order_row FROM billing.orders WHERE id=period_row.order_id FOR UPDATE;
    IF order_row.state<>'PAYMENT_VERIFIED' OR order_row.company_id<>subscription_row.company_id OR order_row.product_id<>subscription_row.product_id
       OR NOT EXISTS(SELECT 1 FROM billing.payment_transactions transaction_row
                     WHERE transaction_row.id=period_row.transaction_id AND transaction_row.order_id=order_row.id
                       AND transaction_row.provider_code='PAYHERE' AND transaction_row.provider_environment='SANDBOX'
                       AND transaction_row.verification_method='PAYHERE_RETRIEVAL'
                       AND transaction_row.provider_state='SUCCEEDED'
                       AND transaction_row.amount=order_row.amount AND transaction_row.currency=order_row.currency)
    THEN RETURN false; END IF;
    SELECT * INTO account_row FROM platform.accounts WHERE id=order_row.account_id FOR UPDATE;
    SELECT * INTO membership_row FROM platform.company_memberships
     WHERE account_id=order_row.account_id AND company_id=company_row.id FOR UPDATE;
    IF NOT FOUND OR account_row.status<>'ACTIVE' OR NOT account_row.email_verified
       OR membership_row.membership_status<>'ACTIVE' THEN RETURN false; END IF;
    SELECT * INTO plan_row FROM platform.catalog_plan_versions WHERE id=period_row.plan_version_id FOR UPDATE;
    IF NOT FOUND OR plan_row.state NOT IN ('PUBLISHED','RETIRED') THEN RETURN false; END IF;
    SELECT * INTO family_row FROM platform.catalog_plan_families WHERE id=plan_row.plan_family_id FOR UPDATE;
    IF NOT FOUND OR family_row.product_id<>product_row.id OR family_row.availability<>'ACTIVE'
       OR period_row.plan_version_id<>order_row.plan_version_id THEN RETURN false; END IF;
    RETURN event_row.lease_until>clock_timestamp();
END;$$;

CREATE OR REPLACE FUNCTION billing.acknowledge_provisioning_readiness(
 p_event uuid,p_token uuid,p_ready boolean,p_correlation uuid) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE event_row billing.provisioning_outbox%ROWTYPE;
        evidence_row billing.provisioning_readiness_evidence%ROWTYPE;
        subscription_row billing.subscriptions%ROWTYPE;
        company_row platform.auth_companies%ROWTYPE;
        product_row platform.catalog_products%ROWTYPE;
        period_row billing.subscription_periods%ROWTYPE;
        order_row billing.orders%ROWTYPE;
        profile_row platform.company_profiles%ROWTYPE;
        account_row platform.accounts%ROWTYPE;
        membership_row platform.company_memberships%ROWTYPE;
        plan_row platform.catalog_plan_versions%ROWTYPE;
        family_row platform.catalog_plan_families%ROWTYPE;
        v_start timestamptz;
        v_now timestamptz;
BEGIN
    IF p_event IS NULL OR p_token IS NULL OR p_ready IS NULL OR p_correlation IS NULL
    THEN RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid readiness acknowledgement'; END IF;
    PERFORM pg_advisory_xact_lock(hashtextextended('PROVISIONING|'||p_event,0));
    SELECT * INTO event_row FROM billing.provisioning_outbox WHERE id=p_event FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='P0002',MESSAGE='Provisioning event unavailable'; END IF;
    v_now:=clock_timestamp();
    IF event_row.state='ACKNOWLEDGED' AND event_row.ack_token=p_token AND p_ready
    THEN RETURN 'ACKNOWLEDGED'; END IF;
    IF event_row.state<>'PROCESSING' OR event_row.lease_token<>p_token OR event_row.lease_until<=v_now
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Stale provisioning acknowledgement'; END IF;
    SELECT * INTO evidence_row FROM billing.provisioning_readiness_evidence WHERE event_id=p_event AND claim_token=p_token
       AND generation=event_row.readiness_generation FOR UPDATE;
    IF NOT p_ready THEN
        IF FOUND AND evidence_row.state='READY'
        THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Ready evidence cannot become a retry'; END IF;
        UPDATE billing.provisioning_outbox
           SET state=CASE WHEN attempts>=5 THEN 'DEAD_LETTER' ELSE 'RETRY' END,
               next_at=v_now+(10*power(2,attempts-1))*interval '1 second',
               lease_token=NULL,lease_until=NULL,readiness_generation=NULL
         WHERE id=p_event;
        RETURN 'RETRY';
    END IF;
    IF NOT FOUND OR evidence_row.state<> 'READY'
       OR evidence_row.subscription_id<>event_row.subscription_id
       OR evidence_row.generation IS DISTINCT FROM event_row.readiness_generation
       OR evidence_row.resource_digest IS NULL OR evidence_row.migration_digest IS NULL
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Authoritative readiness evidence is missing or stale'; END IF;
    SELECT * INTO subscription_row FROM billing.subscriptions WHERE id=event_row.subscription_id FOR UPDATE;
    SELECT * INTO company_row FROM platform.auth_companies WHERE id=subscription_row.company_id FOR UPDATE;
    SELECT * INTO product_row FROM platform.catalog_products WHERE id=subscription_row.product_id FOR UPDATE;
    IF NOT FOUND OR evidence_row.company_id<>company_row.id OR evidence_row.product_id<>product_row.id
       OR company_row.status<>'ACTIVE' OR product_row.availability<>'AVAILABLE' OR NOT product_row.provisioning_supported
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Purchased product or vertical eligibility changed'; END IF;
    SELECT * INTO profile_row FROM platform.company_profiles
     WHERE company_id=company_row.id AND selected_product_id=product_row.id FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Purchased vertical is no longer eligible'; END IF;
    SELECT period_row_src.* INTO period_row FROM billing.subscription_periods period_row_src
     WHERE period_row_src.subscription_id=subscription_row.id AND period_row_src.state='PENDING_READINESS'
       AND period_row_src.sequence=(SELECT max(inner_period.sequence) FROM billing.subscription_periods inner_period
                                    WHERE inner_period.subscription_id=subscription_row.id AND inner_period.state<>'REVIEW')
     FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Stale or superseded readiness request'; END IF;
    IF(SELECT count(*) FROM billing.subscription_periods
       WHERE subscription_id=subscription_row.id AND state='PENDING_READINESS')<>1
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Competing readiness request'; END IF;
    SELECT * INTO order_row FROM billing.orders WHERE id=period_row.order_id FOR UPDATE;
    IF order_row.state<>'PAYMENT_VERIFIED' OR order_row.company_id<>company_row.id OR order_row.product_id<>product_row.id
       OR NOT EXISTS(SELECT 1 FROM billing.payment_transactions transaction_row
                     WHERE transaction_row.id=period_row.transaction_id AND transaction_row.order_id=order_row.id
                       AND transaction_row.provider_code='PAYHERE' AND transaction_row.provider_environment='SANDBOX'
                       AND transaction_row.verification_method='PAYHERE_RETRIEVAL'
                       AND transaction_row.provider_state='SUCCEEDED'
                       AND transaction_row.amount=order_row.amount AND transaction_row.currency=order_row.currency)
    THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Payment confirmation is stale or reversed'; END IF;
    SELECT * INTO account_row FROM platform.accounts WHERE id=order_row.account_id FOR UPDATE;
    SELECT * INTO membership_row FROM platform.company_memberships
     WHERE account_id=order_row.account_id AND company_id=company_row.id FOR UPDATE;
    v_now:=clock_timestamp();
    IF event_row.lease_until<=v_now THEN
        RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Provisioning lease expired during authority checks';
    END IF;
    IF NOT FOUND OR account_row.status<>'ACTIVE' OR NOT account_row.email_verified
       OR membership_row.membership_status<>'ACTIVE' THEN
        UPDATE billing.subscription_periods SET state='REVIEW' WHERE id=period_row.id;
        PERFORM billing.subscription_audit(period_row.id,'SUBSCRIPTION_REVIEW','PENDING_READINESS','ACTIVATION_AUTHORITY_CHANGED',p_correlation);
        UPDATE billing.provisioning_outbox SET state='ACKNOWLEDGED',ack_token=p_token,
               lease_token=NULL,lease_until=NULL,readiness_generation=evidence_row.generation
         WHERE id=p_event;
        RETURN 'ACKNOWLEDGED';
    END IF;
    SELECT * INTO plan_row FROM platform.catalog_plan_versions WHERE id=period_row.plan_version_id FOR UPDATE;
    IF NOT FOUND OR plan_row.state NOT IN ('PUBLISHED','RETIRED') THEN
        RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Purchased plan eligibility changed';
    END IF;
    SELECT * INTO family_row FROM platform.catalog_plan_families WHERE id=plan_row.plan_family_id FOR UPDATE;
    IF NOT FOUND OR family_row.product_id<>product_row.id OR family_row.availability<>'ACTIVE'
       OR period_row.plan_version_id<>order_row.plan_version_id THEN
        RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Purchased vertical plan changed';
    END IF;
    v_now:=clock_timestamp();
    IF event_row.lease_until<=v_now THEN
        RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Provisioning lease expired during authority checks';
    END IF;
    SELECT greatest(v_now,COALESCE(max(valid_until),v_now)) INTO v_start
      FROM billing.subscription_periods WHERE subscription_id=subscription_row.id AND state='ALLOCATED';
    UPDATE billing.subscription_periods SET state='ALLOCATED',
           valid_from=v_start,valid_until=v_start+interval '720 hours' WHERE id=period_row.id;
    PERFORM billing.subscription_audit(period_row.id,'ACTIVATE_SUBSCRIPTION','PENDING_READINESS','TRUSTED_PROVISIONING_READY',p_correlation);
    UPDATE billing.subscriptions SET ready_at=COALESCE(ready_at,v_now) WHERE id=subscription_row.id;
    UPDATE billing.provisioning_outbox SET state='ACKNOWLEDGED',ack_token=p_token,
           lease_token=NULL,lease_until=NULL,readiness_generation=evidence_row.generation
     WHERE id=p_event;
    RETURN 'ACKNOWLEDGED';
END;$$;

REVOKE ALL ON FUNCTION billing.provisioning_eligibility(uuid,uuid),
              billing.acknowledge_provisioning_readiness(uuid,uuid,boolean,uuid)
FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
