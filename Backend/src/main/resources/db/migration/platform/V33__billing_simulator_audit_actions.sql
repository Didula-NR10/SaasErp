ALTER TABLE platform.security_audit_events
    DROP CONSTRAINT security_audit_events_action_check;

ALTER TABLE platform.security_audit_events
    ADD CONSTRAINT security_audit_events_action_check CHECK (action IN (
        'LOGIN_SUCCEEDED','LOGIN_DENIED','AUTHORIZATION_DENIED','ROLE_CHANGED',
        'FACTOR_ADDED','FACTOR_REMOVED','FACTOR_RECOVERY_STARTED','RECOVERY_CODES_REPLACED',
        'PASSWORD_CHANGED','PASSWORD_RESET','EMAIL_VERIFIED','MFA_ENROLLMENT_APPROVED',
        'SESSION_REVOKED','SESSIONS_REVOKED','STEP_UP_CREATED','STEP_UP_SUCCEEDED',
        'STEP_UP_DENIED','STEP_UP_CONSUMED','DUAL_APPROVAL_REQUESTED','DUAL_APPROVAL_GRANTED',
        'DUAL_APPROVAL_CANCELLED','DUAL_APPROVAL_EXPIRED','DUAL_APPROVAL_CONSUMED',
        'REGISTRATION_POLICY_CHANGED','ACCOUNT_APPROVED','ACCOUNT_REJECTED','ACCOUNT_SUSPENDED',
        'ACCOUNT_REACTIVATED','COMPANY_REGISTERED','COMPANY_SUSPENDED','COMPANY_REACTIVATED',
        'MEMBERSHIP_INVITATION_CREATED','MEMBERSHIP_INVITATION_ACCEPTED',
        'MEMBERSHIP_INVITATION_REVOKED','MEMBERSHIP_SUSPENDED','MEMBERSHIP_REACTIVATED',
        'MEMBERSHIP_REMOVED','CATALOG_PRODUCT_CREATED','CATALOG_PRODUCT_UPDATED',
        'CATALOG_PRODUCT_AVAILABILITY_CHANGED','CATALOG_PLAN_CREATED','CATALOG_PLAN_DRAFT_CREATED',
        'CATALOG_PLAN_DRAFT_UPDATED','CATALOG_PLAN_PUBLISHED','CATALOG_PLAN_RETIRED',
        'CATALOG_FEATURE_UPDATED','SUPPORT_TICKET_CREATED','SUPPORT_TICKET_ASSIGNED',
        'SUPPORT_TICKET_REPLIED','SUPPORT_TICKET_STATUS_CHANGED','SUPPORT_TICKET_PRIORITY_CHANGED',
        'ANNOUNCEMENT_CREATED','ANNOUNCEMENT_PUBLISHED','ANNOUNCEMENT_WITHDRAWN',
        'NOTIFICATION_CREATED','NOTIFICATION_DELIVERY_ATTEMPTED','NOTIFICATION_DELIVERED',
        'NOTIFICATION_PERMANENT_FAILURE','DASHBOARD_READ','AUDIT_READ','OPERATIONAL_HEALTH_READ',
        'BILLING_ORDER_CREATED','BILLING_ORDER_CANCELLED','BILLING_ORDER_EXPIRED','BILLING_ORDER_READ',
        'BILLING_PAYMENT_ATTEMPT_CREATED','BILLING_PAYMENT_CHECKOUT_RECORDED',
        'BILLING_PAYMENT_EVENT_APPLIED','BILLING_PAYMENT_RECONCILIATION_REQUIRED',
        'BILLING_PAYMENT_STATUS_READ'
    ));

CREATE FUNCTION platform.record_billing_audit(
    p_actor uuid,p_company uuid,p_action text,p_target_type text,
    p_target_id text,p_outcome text,p_correlation uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE
    v_id uuid:=pg_catalog.gen_random_uuid();
    v_time timestamptz:=pg_catalog.clock_timestamp();
BEGIN
    IF p_action NOT IN (
           'BILLING_PAYMENT_ATTEMPT_CREATED','BILLING_PAYMENT_CHECKOUT_RECORDED',
           'BILLING_PAYMENT_EVENT_APPLIED','BILLING_PAYMENT_RECONCILIATION_REQUIRED',
           'BILLING_PAYMENT_STATUS_READ')
       OR p_target_type NOT IN ('BILLING_ORDER','PAYMENT_ATTEMPT')
       OR p_outcome NOT IN ('SUCCEEDED','FAILED','DENIED')
       OR p_correlation IS NULL
       OR (p_target_id IS NOT NULL AND
           (pg_catalog.length(p_target_id)>128 OR p_target_id !~ '^[A-Za-z0-9._:-]{1,128}$'))
       OR (p_actor IS NOT NULL AND NOT EXISTS(
           SELECT 1 FROM platform.accounts WHERE id=p_actor))
       OR (p_company IS NOT NULL AND NOT EXISTS(
           SELECT 1 FROM platform.auth_companies WHERE id=p_company))
    THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid billing audit event';
    END IF;

    INSERT INTO platform.security_audit_events(
        id,actor_id,company_id,action,target_type,target_id,outcome,
        occurred_at,correlation_id,event_digest)
    VALUES(
        v_id,p_actor,p_company,p_action,p_target_type,p_target_id,p_outcome,
        v_time,p_correlation,
        pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(
            pg_catalog.jsonb_build_array(
                v_id,p_actor,p_company,p_action,p_target_type,p_target_id,
                p_outcome,v_time,p_correlation)::text,'UTF8')),'hex'));
    RETURN v_id;
END;
$$;

REVOKE ALL ON FUNCTION platform.record_billing_audit(
    uuid,uuid,text,text,text,text,uuid)
    FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
