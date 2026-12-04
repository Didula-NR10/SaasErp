-- The boolean remains legacy metadata, never paid-access authority.
CREATE FUNCTION platform.company_has_paid_access(p_company uuid) RETURNS boolean
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF to_regclass('billing.subscription_periods') IS NULL THEN RETURN false; END IF;
 RETURN EXISTS(SELECT 1 FROM billing.subscription_periods p WHERE p.company_id=p_company
  AND p.state='ALLOCATED' AND p.valid_from<=clock_timestamp() AND clock_timestamp()<p.valid_until);
END;$$;
REVOKE ALL ON FUNCTION platform.company_has_paid_access(uuid) FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;

CREATE OR REPLACE FUNCTION platform.authorize_company_session(
    p_session uuid,p_account uuid,p_company uuid,p_hostname text,p_permission text)
RETURNS boolean LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    PERFORM 1
    FROM platform.authentication_sessions s
    JOIN platform.accounts a ON a.id=s.account_id
    JOIN platform.company_memberships m ON m.account_id=a.id AND m.company_id=s.company_id
    JOIN platform.auth_companies c ON c.id=m.company_id
    JOIN platform.authorization_role_permissions rp
      ON rp.scope='COMPANY' AND rp.role_code=m.auth_role AND rp.permission_code=p_permission
    WHERE s.id=p_session AND s.account_id=p_account AND s.company_id=p_company
      AND s.hostname=p_hostname AND s.revoked_at IS NULL
      AND s.created_at+CASE WHEN s.privileged_session THEN INTERVAL '8 hours' ELSE INTERVAL '12 hours' END>clock_timestamp()
      AND a.status='ACTIVE' AND a.email_verified AND NOT a.privileged AND a.security_version=s.account_version
      AND m.membership_status='ACTIVE' AND NOT m.privileged AND m.auth_role<>'PLATFORM_ADMIN'
      AND m.security_version=s.membership_version
      AND c.status='ACTIVE'
      AND (platform.company_has_paid_access(c.id) OR p_permission IN (
          'company.billing.read','company.billing.purchase','company.billing.cancel'))
      AND c.hostname=s.hostname AND c.security_version=s.company_version
      AND (s.assurance='WEBAUTHN' AND EXISTS(
             SELECT 1 FROM platform.webauthn_credentials w WHERE w.account_id=a.id AND w.company_id=c.id)
        OR s.assurance='TOTP' AND c.totp_allowed AND m.totp_allowed AND EXISTS(
             SELECT 1 FROM platform.account_totp t WHERE t.account_id=a.id AND t.company_id=c.id AND t.enabled)
        OR s.assurance='PASSWORD' AND m.auth_role='EMPLOYEE'
            AND NOT a.mfa_required AND NOT m.mfa_required AND NOT m.mfa_enrolled AND NOT c.mfa_required
            AND NOT EXISTS(SELECT 1 FROM platform.webauthn_credentials w WHERE w.account_id=a.id AND w.company_id=c.id)
            AND NOT EXISTS(SELECT 1 FROM platform.account_totp t WHERE t.account_id=a.id AND t.company_id=c.id AND t.enabled))
    FOR UPDATE OF s,a,m,c,rp;
    RETURN FOUND;
END;
$$;

CREATE OR REPLACE FUNCTION platform.assign_company_role(
    p_session uuid,p_actor uuid,p_company uuid,p_hostname text,p_target uuid,
    p_expected_role text,p_new_role text,p_approval uuid,p_digest text,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_approval platform.dual_approvals%ROWTYPE; v_current_role text; v_digest text;
BEGIN
    IF p_session IS NULL OR p_actor IS NULL OR p_company IS NULL OR p_hostname IS NULL
       OR p_target IS NULL OR p_expected_role IS NULL OR p_new_role IS NULL
       OR p_approval IS NULL OR p_digest IS NULL OR p_correlation IS NULL
       OR p_target=p_actor OR p_expected_role NOT IN ('OWNER','ADMIN','MANAGER','CASHIER','EMPLOYEE')
       OR p_new_role NOT IN ('OWNER','ADMIN','MANAGER','CASHIER','EMPLOYEE')
       OR p_expected_role=p_new_role
       OR NOT platform.authorize_company_session(p_session,p_actor,p_company,p_hostname,'company.roles.manage')
    THEN RETURN false; END IF;
    v_digest:=platform.company_role_operation_digest(p_company,p_target,p_expected_role,p_new_role);
    IF p_digest IS DISTINCT FROM v_digest THEN RETURN false; END IF;
    SELECT * INTO v_approval FROM platform.dual_approvals WHERE id=p_approval FOR UPDATE;
    IF NOT FOUND OR v_approval.requester_id<>p_actor OR v_approval.requester_session_id<>p_session
       OR v_approval.company_id<>p_company OR v_approval.hostname<>p_hostname
       OR v_approval.permission_code<>'company.roles.manage' OR v_approval.target_type<>'MEMBERSHIP'
       OR v_approval.target_id<>p_target::text OR v_approval.details_digest<>v_digest
       OR v_approval.status<>'APPROVED' OR v_approval.approver_id IS NULL
       OR v_approval.approver_id=p_actor OR v_approval.approver_id=p_target THEN RETURN false; END IF;
    PERFORM 1 FROM platform.auth_companies
      WHERE id=p_company AND hostname=p_hostname AND status='ACTIVE' AND platform.company_has_paid_access(id) FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;
    SELECT m.auth_role INTO v_current_role FROM platform.company_memberships m
      JOIN platform.accounts a ON a.id=m.account_id
      WHERE m.account_id=p_target AND m.company_id=p_company AND m.membership_status='ACTIVE'
        AND NOT m.privileged AND m.auth_role<>'PLATFORM_ADMIN'
        AND a.status='ACTIVE' AND a.email_verified AND NOT a.privileged AND m.auth_role=p_expected_role
      FOR UPDATE OF m,a;
    IF NOT FOUND THEN RETURN false; END IF;
    IF v_current_role='OWNER' AND p_new_role<>'OWNER'
       AND (SELECT count(*) FROM platform.company_memberships
            WHERE company_id=p_company AND membership_status='ACTIVE' AND auth_role='OWNER')<=1
    THEN RETURN false; END IF;
    IF NOT platform.consume_dual_approval(p_approval,p_session,p_actor,p_company,p_hostname,
        'company.roles.manage','MEMBERSHIP',p_target::text,v_digest,p_correlation) THEN RETURN false; END IF;
    PERFORM pg_catalog.set_config('hich.security.actor_id',p_actor::text,true);
    UPDATE platform.company_memberships SET auth_role=p_new_role
      WHERE account_id=p_target AND company_id=p_company
        AND membership_status='ACTIVE' AND auth_role=p_expected_role;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='40001',MESSAGE='Role assignment state changed'; END IF;
    PERFORM platform.record_security_audit(p_actor,p_company,'ROLE_CHANGED',
        'MEMBERSHIP',p_target::text,'SUCCEEDED',p_correlation);
    INSERT INTO platform.security_notifications(id,account_id,company_id,kind)
    VALUES(pg_catalog.gen_random_uuid(),p_target,p_company,'MEMBERSHIP_ROLE_CHANGED');
    RETURN true;
END;
$$;

CREATE OR REPLACE FUNCTION platform.create_company_invitation(
    p_id uuid,p_session uuid,p_actor uuid,p_company uuid,p_hostname text,p_target_email text,
    p_token_digest text,p_idempotency_digest text,p_encrypted_delivery text,p_correlation uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_existing platform.company_invitations%ROWTYPE; v_target uuid; v_membership platform.company_memberships%ROWTYPE;
    v_membership_version bigint; v_account_version bigint; v_expires timestamptz;
BEGIN
    IF p_id IS NULL OR p_target_email IS NULL OR p_target_email<>lower(btrim(p_target_email))
       OR p_target_email !~ '^[^[:space:]@]+@[^[:space:]@]+$'
       OR p_token_digest IS NULL OR p_token_digest !~ '^[0-9a-f]{64}$'
       OR p_idempotency_digest IS NULL OR p_idempotency_digest !~ '^[0-9a-f]{64}$'
       OR p_encrypted_delivery IS NULL OR pg_catalog.octet_length(p_encrypted_delivery)>8192
       OR p_correlation IS NULL
       OR NOT platform.authorize_company_session(p_session,p_actor,p_company,p_hostname,'company.members.invite')
    THEN RETURN NULL; END IF;
    SELECT * INTO v_existing FROM platform.company_invitations
      WHERE company_id=p_company AND inviter_account_id=p_actor AND idempotency_digest=p_idempotency_digest
      FOR UPDATE;
    IF FOUND THEN
        IF v_existing.target_email<>p_target_email THEN RETURN NULL; END IF;
        RETURN v_existing.id;
    END IF;
    PERFORM 1 FROM platform.auth_companies c
      WHERE c.id=p_company AND c.hostname=p_hostname AND c.status='ACTIVE' AND platform.company_has_paid_access(c.id) FOR UPDATE;
    IF NOT FOUND THEN RETURN NULL; END IF;
    SELECT m.security_version,a.security_version INTO v_membership_version,v_account_version
      FROM platform.company_memberships m JOIN platform.accounts a ON a.id=m.account_id
      WHERE m.company_id=p_company AND m.account_id=p_actor AND m.membership_status='ACTIVE'
        AND a.status='ACTIVE' AND a.email_verified AND NOT a.privileged
      FOR UPDATE OF m,a;
    IF NOT FOUND THEN RETURN NULL; END IF;
    SELECT a.id INTO v_target FROM platform.accounts a WHERE a.normalized_email=p_target_email;
    IF v_target IS NOT NULL THEN
        SELECT * INTO v_membership FROM platform.company_memberships
          WHERE company_id=p_company AND account_id=v_target FOR UPDATE;
        IF FOUND THEN RETURN NULL; END IF;
    END IF;
    v_expires:=clock_timestamp()+INTERVAL '24 hours';
    INSERT INTO platform.company_invitations(id,company_id,target_email,target_account_id,target_role,
        inviter_account_id,inviter_membership_version,inviter_account_version,hostname,token_digest,idempotency_digest,expires_at)
    VALUES(p_id,p_company,p_target_email,v_target,'EMPLOYEE',p_actor,v_membership_version,v_account_version,
        p_hostname,p_token_digest,p_idempotency_digest,v_expires)
    ON CONFLICT DO NOTHING;
    IF NOT FOUND THEN RETURN NULL; END IF;
    INSERT INTO platform.company_invitation_outbox(id,invitation_id,company_id,recipient_email,
        delivery_hostname,encrypted_delivery)
    VALUES(pg_catalog.gen_random_uuid(),p_id,p_company,p_target_email,p_hostname,p_encrypted_delivery);
    PERFORM platform.record_security_audit(p_actor,p_company,'MEMBERSHIP_INVITATION_CREATED',
        'MEMBERSHIP',p_id::text,'SUCCEEDED',p_correlation);
    RETURN p_id;
END;
$$;

CREATE OR REPLACE FUNCTION platform.accept_company_invitation(
    p_token_digest text,p_account uuid,p_account_version bigint,p_hostname text,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_company uuid; v_invitation platform.company_invitations%ROWTYPE;
    v_account platform.accounts%ROWTYPE; v_company_row platform.auth_companies%ROWTYPE;
    v_inviter_account platform.accounts%ROWTYPE;
    v_inviter_membership platform.company_memberships%ROWTYPE; v_membership platform.company_memberships%ROWTYPE;
    v_mfa_required boolean;
BEGIN
    IF p_token_digest IS NULL OR p_token_digest !~ '^[0-9a-f]{64}$'
       OR p_account IS NULL OR p_account_version IS NULL OR p_hostname IS NULL OR p_correlation IS NULL
    THEN RETURN false; END IF;
    SELECT company_id INTO v_company FROM platform.company_invitations
      WHERE token_digest=p_token_digest AND hostname=p_hostname;
    IF NOT FOUND THEN RETURN false; END IF;
    SELECT * INTO v_company_row FROM platform.auth_companies
      WHERE id=v_company AND hostname=p_hostname FOR UPDATE;
    IF NOT FOUND OR v_company_row.status<>'ACTIVE' OR NOT platform.company_has_paid_access(v_company_row.id) THEN RETURN false; END IF;
    SELECT * INTO v_invitation FROM platform.company_invitations
      WHERE token_digest=p_token_digest AND company_id=v_company AND hostname=p_hostname FOR UPDATE;
    IF NOT FOUND OR v_invitation.status<>'PENDING'
       OR clock_timestamp()>=v_invitation.expires_at THEN RETURN false; END IF;
    SELECT * INTO v_inviter_membership FROM platform.company_memberships
      WHERE company_id=v_company AND account_id=v_invitation.inviter_account_id FOR UPDATE;
    IF NOT FOUND OR v_inviter_membership.membership_status<>'ACTIVE'
       OR v_inviter_membership.security_version<>v_invitation.inviter_membership_version
       OR NOT EXISTS(SELECT 1 FROM platform.authorization_role_permissions rp
           WHERE rp.scope='COMPANY' AND rp.role_code=v_inviter_membership.auth_role
             AND rp.permission_code='company.members.invite')
    THEN RETURN false; END IF;
    SELECT * INTO v_inviter_account FROM platform.accounts
      WHERE id=v_invitation.inviter_account_id AND security_version=v_invitation.inviter_account_version
      FOR UPDATE;
    IF NOT FOUND OR v_inviter_account.status<>'ACTIVE' OR NOT v_inviter_account.email_verified
       OR v_inviter_account.privileged THEN RETURN false; END IF;
    SELECT * INTO v_account FROM platform.accounts
      WHERE id=p_account AND security_version=p_account_version FOR UPDATE;
    IF NOT FOUND OR v_account.normalized_email<>v_invitation.target_email
       OR v_account.status<>'ACTIVE' OR NOT v_account.email_verified OR v_account.privileged
       OR (v_invitation.target_account_id IS NOT NULL AND v_invitation.target_account_id<>v_account.id)
    THEN RETURN false; END IF;
    SELECT * INTO v_membership FROM platform.company_memberships
      WHERE company_id=v_company AND account_id=v_account.id FOR UPDATE;
    IF FOUND THEN RETURN false; END IF;
    v_mfa_required:=v_account.mfa_required OR v_company_row.mfa_required;
    INSERT INTO platform.company_memberships(account_id,company_id,membership_status,auth_role,
        mfa_required,totp_allowed,mfa_enrollment_until)
    VALUES(v_account.id,v_company,CASE WHEN v_mfa_required THEN 'PENDING_ENROLLMENT' ELSE 'ACTIVE' END,
        'EMPLOYEE',v_mfa_required,v_company_row.totp_allowed,NULL)
    ON CONFLICT(account_id,company_id) DO NOTHING;
    IF NOT FOUND THEN RETURN false; END IF;
    UPDATE platform.company_invitations SET status='ACCEPTED',accepted_at=clock_timestamp(),
        target_account_id=v_account.id WHERE id=v_invitation.id AND status='PENDING';
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='40001',MESSAGE='Invitation state changed'; END IF;
    INSERT INTO platform.security_notifications(id,account_id,company_id,kind)
    VALUES(pg_catalog.gen_random_uuid(),v_account.id,v_company,'COMPANY_INVITATION_ACCEPTED'),
          (pg_catalog.gen_random_uuid(),v_invitation.inviter_account_id,v_company,'COMPANY_INVITATION_ACCEPTED');
    PERFORM platform.record_security_audit(v_account.id,v_company,'MEMBERSHIP_INVITATION_ACCEPTED',
        'MEMBERSHIP',v_invitation.id::text,'SUCCEEDED',p_correlation);
    RETURN true;
END;
$$;

CREATE OR REPLACE FUNCTION platform.transition_company_membership(
    p_session uuid,p_actor uuid,p_company uuid,p_hostname text,p_target uuid,
    p_expected text,p_requested text,p_operation text,p_approval uuid,p_digest text,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_permission text; v_action text; v_status text; v_approval platform.dual_approvals%ROWTYPE;
    v_expected_digest text;
BEGIN
    IF p_session IS NULL OR p_actor IS NULL OR p_company IS NULL OR p_hostname IS NULL
       OR p_target IS NULL OR p_expected IS NULL OR p_requested IS NULL OR p_operation IS NULL
       OR p_approval IS NULL OR p_digest IS NULL OR p_correlation IS NULL
    THEN RETURN false; END IF;
    IF p_operation='SUSPEND' AND p_expected='ACTIVE' AND p_requested='SUSPENDED' THEN
        v_permission:='company.members.suspend'; v_action:='MEMBERSHIP_SUSPENDED';
    ELSIF p_operation='REACTIVATE' AND p_expected='SUSPENDED' AND p_requested='ACTIVE' THEN
        v_permission:='company.members.suspend'; v_action:='MEMBERSHIP_REACTIVATED';
    ELSIF p_operation='REMOVE' AND p_expected IN ('ACTIVE','SUSPENDED') AND p_requested='REMOVED' THEN
        v_permission:='company.members.remove'; v_action:='MEMBERSHIP_REMOVED';
    ELSE RETURN false; END IF;
    IF p_target=p_actor OR NOT platform.authorize_company_session(
        p_session,p_actor,p_company,p_hostname,v_permission) THEN RETURN false; END IF;
    v_expected_digest:=platform.company_membership_transition_digest(
        p_company,p_target,v_permission,p_operation,p_expected,p_requested);
    IF p_digest IS DISTINCT FROM v_expected_digest THEN RETURN false; END IF;
    PERFORM 1 FROM platform.auth_companies
      WHERE id=p_company AND hostname=p_hostname AND status='ACTIVE' AND platform.company_has_paid_access(id) FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;
    SELECT m.membership_status INTO v_status FROM platform.company_memberships m
      JOIN platform.accounts a ON a.id=m.account_id
      WHERE m.company_id=p_company AND m.account_id=p_target AND m.membership_status=p_expected
        AND NOT m.privileged AND m.auth_role<>'PLATFORM_ADMIN'
        AND a.status='ACTIVE' AND a.email_verified AND NOT a.privileged
      FOR UPDATE OF m,a;
    IF NOT FOUND THEN RETURN false; END IF;
    IF v_status='ACTIVE' AND p_requested<>'ACTIVE'
       AND (SELECT count(*) FROM platform.company_memberships
            WHERE company_id=p_company AND membership_status='ACTIVE' AND auth_role='OWNER')<=1
       AND EXISTS(SELECT 1 FROM platform.company_memberships
            WHERE company_id=p_company AND account_id=p_target AND auth_role='OWNER')
    THEN RETURN false; END IF;
    SELECT * INTO v_approval FROM platform.dual_approvals WHERE id=p_approval FOR UPDATE;
    IF NOT FOUND OR v_approval.requester_id<>p_actor OR v_approval.requester_session_id<>p_session
       OR v_approval.company_id<>p_company OR v_approval.hostname<>p_hostname
       OR v_approval.permission_code<>v_permission OR v_approval.target_type<>'MEMBERSHIP'
       OR v_approval.target_id<>p_target::text OR v_approval.details_digest<>v_expected_digest
       OR v_approval.approver_id IS NULL OR v_approval.approver_id=p_actor
       OR v_approval.approver_id=p_target OR v_approval.status<>'APPROVED'
    THEN RETURN false; END IF;
    IF NOT platform.consume_dual_approval(p_approval,p_session,p_actor,p_company,p_hostname,
        v_permission,'MEMBERSHIP',p_target::text,v_expected_digest,p_correlation) THEN RETURN false; END IF;
    UPDATE platform.company_memberships SET membership_status=p_requested
      WHERE company_id=p_company AND account_id=p_target AND membership_status=p_expected;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='40001',MESSAGE='Membership state changed'; END IF;
    PERFORM platform.record_security_audit(p_actor,p_company,v_action,
        'MEMBERSHIP',p_target::text,'SUCCEEDED',p_correlation);
    INSERT INTO platform.security_notifications(id,account_id,company_id,kind)
    VALUES(pg_catalog.gen_random_uuid(),p_target,p_company,v_action);
    RETURN true;
END;
$$;

CREATE OR REPLACE FUNCTION platform.authorize_customer_session(
 p_session uuid,p_account uuid,p_hostname text,p_company uuid)
RETURNS boolean LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF p_session IS NULL OR p_account IS NULL OR p_hostname IS NULL THEN RETURN false; END IF;
 PERFORM 1
 FROM platform.authentication_sessions s
 JOIN platform.accounts a ON a.id=s.account_id
 JOIN platform.auth_companies c ON c.id=s.company_id
 JOIN platform.company_memberships m ON m.account_id=a.id AND m.company_id=c.id
 WHERE s.id=p_session AND s.account_id=p_account
   AND s.hostname=p_hostname AND s.revoked_at IS NULL
   AND s.created_at+CASE WHEN s.privileged_session THEN INTERVAL '8 hours' ELSE INTERVAL '12 hours' END>clock_timestamp()
   AND s.privileged_session=false
   AND a.status='ACTIVE' AND a.email_verified AND NOT a.privileged
   AND a.security_version=s.account_version
   AND m.membership_status='ACTIVE' AND NOT m.privileged
   AND m.security_version=s.membership_version
   AND c.status='ACTIVE' AND platform.company_has_paid_access(c.id)
   AND c.security_version=s.company_version
   AND c.hostname=s.hostname
   AND (p_company IS NULL OR s.company_id=p_company);
 RETURN FOUND;
END;
$$;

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
        'BILLING_PAYMENT_STATUS_READ','BILLING_SUBSCRIPTION_ALLOCATED','BILLING_SUBSCRIPTION_ACTIVATED','BILLING_SUBSCRIPTION_REVIEW'
    ));
ALTER TABLE platform.security_audit_events DROP CONSTRAINT security_audit_events_target_type_check;
ALTER TABLE platform.security_audit_events ADD CONSTRAINT security_audit_events_target_type_check CHECK(target_type IN (
 'ACCOUNT','COMPANY','MEMBERSHIP','SESSION','PERMISSION','CREDENTIAL','STEP_UP','APPROVAL','RESOURCE',
 'SUPPORT_TICKET','NOTIFICATION','ANNOUNCEMENT','AUDIT','BILLING_ORDER','PAYMENT_ATTEMPT','SUBSCRIPTION_PERIOD'));

CREATE FUNCTION platform.record_subscription_audit(p_actor uuid,p_company uuid,p_period uuid,p_operation text,p_correlation uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_id uuid:=gen_random_uuid();v_action text;v_now timestamptz:=clock_timestamp();
BEGIN
 v_action:=CASE p_operation WHEN 'ALLOCATE_SUBSCRIPTION' THEN 'BILLING_SUBSCRIPTION_ALLOCATED'
  WHEN 'ACTIVATE_SUBSCRIPTION' THEN 'BILLING_SUBSCRIPTION_ACTIVATED' WHEN 'SUBSCRIPTION_REVIEW' THEN 'BILLING_SUBSCRIPTION_REVIEW' END;
 IF v_action IS NULL OR p_actor IS NULL OR p_company IS NULL OR p_period IS NULL OR p_correlation IS NULL THEN
  RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid subscription audit'; END IF;
 INSERT INTO platform.security_audit_events(id,actor_id,company_id,action,target_type,target_id,outcome,occurred_at,correlation_id,event_digest)
 VALUES(v_id,p_actor,p_company,v_action,'SUBSCRIPTION_PERIOD',p_period::text,'SUCCEEDED',v_now,p_correlation,
 encode(sha256(convert_to(jsonb_build_array(v_id,p_actor,p_company,v_action,p_period,v_now,p_correlation)::text,'UTF8')),'hex'));
 RETURN v_id;
END;$$;
REVOKE ALL ON FUNCTION platform.record_subscription_audit(uuid,uuid,uuid,text,uuid) FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
