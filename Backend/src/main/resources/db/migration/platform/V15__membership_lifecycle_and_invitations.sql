-- Replace the ambiguous active flag with one authoritative membership lifecycle.
ALTER TABLE platform.company_memberships
    ADD COLUMN membership_status varchar(24) NOT NULL DEFAULT 'PENDING_ENROLLMENT';
UPDATE platform.company_memberships
   SET membership_status=CASE WHEN active THEN 'ACTIVE' ELSE 'SUSPENDED' END;
ALTER TABLE platform.company_memberships
    ADD CONSTRAINT company_memberships_membership_status_check
        CHECK (membership_status IN ('PENDING_ENROLLMENT','ACTIVE','SUSPENDED','REMOVED'));
DROP TRIGGER membership_security_changed ON platform.company_memberships;
ALTER TABLE platform.company_memberships DROP COLUMN active;
CREATE TRIGGER membership_security_changed
    BEFORE UPDATE OF membership_status,mfa_required,privileged ON platform.company_memberships
    FOR EACH ROW EXECUTE FUNCTION platform.bump_auth_security_version();

INSERT INTO platform.authorization_permissions(scope,code) VALUES
    ('COMPANY','company.members.invite'),
    ('COMPANY','company.members.suspend'),
    ('COMPANY','company.members.remove');
SELECT pg_catalog.set_config('hich.security.actor_id','00000000-0000-0000-0000-000000000000',true);
INSERT INTO platform.authorization_role_permissions(scope,role_code,permission_code)
SELECT 'COMPANY',role_code,permission_code
FROM (VALUES ('OWNER','company.members.invite'),('ADMIN','company.members.invite'),
             ('OWNER','company.members.suspend'),('ADMIN','company.members.suspend'),
             ('OWNER','company.members.remove'),('ADMIN','company.members.remove'))
    grants(role_code,permission_code);
SELECT pg_catalog.set_config('hich.security.actor_id','',true);

CREATE TABLE platform.company_invitations (
    id uuid PRIMARY KEY,
    company_id uuid NOT NULL REFERENCES platform.auth_companies(id),
    target_email varchar(254) COLLATE "C" NOT NULL
        CHECK (target_email=lower(btrim(target_email)) AND target_email ~ '^[^[:space:]@]+@[^[:space:]@]+$'),
    target_account_id uuid REFERENCES platform.accounts(id),
    target_role varchar(24) NOT NULL CHECK (target_role='EMPLOYEE'),
    inviter_account_id uuid NOT NULL REFERENCES platform.accounts(id),
    inviter_membership_version bigint NOT NULL CHECK (inviter_membership_version>0),
    inviter_account_version bigint NOT NULL CHECK (inviter_account_version>0),
    hostname varchar(253) NOT NULL,
    token_digest char(64) NOT NULL UNIQUE CHECK (token_digest ~ '^[0-9a-f]{64}$'),
    idempotency_digest char(64) NOT NULL CHECK (idempotency_digest ~ '^[0-9a-f]{64}$'),
    status varchar(16) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING','ACCEPTED','REVOKED','EXPIRED')),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    expires_at timestamptz NOT NULL,
    accepted_at timestamptz,
    revoked_at timestamptz,
    CHECK (expires_at>created_at AND expires_at<=created_at+INTERVAL '24 hours'),
    CHECK ((status='ACCEPTED')=(accepted_at IS NOT NULL)),
    CHECK ((status='REVOKED')=(revoked_at IS NOT NULL)),
    UNIQUE(company_id,inviter_account_id,idempotency_digest)
);
CREATE UNIQUE INDEX company_invitations_pending_email_idx
    ON platform.company_invitations(company_id,target_email) WHERE status='PENDING';
CREATE INDEX company_invitations_pending_page_idx
    ON platform.company_invitations(company_id,created_at DESC,id) WHERE status='PENDING';
CREATE INDEX company_invitations_expiry_idx
    ON platform.company_invitations(expires_at) WHERE status='PENDING';

CREATE TABLE platform.company_invitation_outbox (
    id uuid PRIMARY KEY,
    invitation_id uuid NOT NULL UNIQUE REFERENCES platform.company_invitations(id),
    company_id uuid NOT NULL REFERENCES platform.auth_companies(id),
    recipient_email varchar(254) COLLATE "C" NOT NULL,
    delivery_hostname varchar(253) NOT NULL,
    encrypted_delivery text NOT NULL CHECK (octet_length(encrypted_delivery)<=8192),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    delivered_at timestamptz,
    CHECK (recipient_email=lower(btrim(recipient_email)))
);
CREATE INDEX company_invitation_outbox_pending_idx
    ON platform.company_invitation_outbox(created_at) WHERE delivered_at IS NULL;

ALTER TABLE platform.security_audit_events DROP CONSTRAINT security_audit_events_action_check;
ALTER TABLE platform.security_audit_events ADD CONSTRAINT security_audit_events_action_check CHECK (action IN (
    'LOGIN_SUCCEEDED','LOGIN_DENIED','AUTHORIZATION_DENIED','ROLE_CHANGED',
    'FACTOR_ADDED','FACTOR_REMOVED','FACTOR_RECOVERY_STARTED','RECOVERY_CODES_REPLACED',
    'PASSWORD_CHANGED','PASSWORD_RESET','EMAIL_VERIFIED','MFA_ENROLLMENT_APPROVED',
    'SESSION_REVOKED','SESSIONS_REVOKED','STEP_UP_CREATED','STEP_UP_SUCCEEDED',
    'STEP_UP_DENIED','STEP_UP_CONSUMED','DUAL_APPROVAL_REQUESTED',
    'DUAL_APPROVAL_GRANTED','DUAL_APPROVAL_CANCELLED','DUAL_APPROVAL_EXPIRED',
    'DUAL_APPROVAL_CONSUMED','MEMBERSHIP_INVITATION_CREATED',
    'MEMBERSHIP_INVITATION_ACCEPTED','MEMBERSHIP_INVITATION_REVOKED',
    'MEMBERSHIP_SUSPENDED','MEMBERSHIP_REACTIVATED','MEMBERSHIP_REMOVED'));

CREATE OR REPLACE FUNCTION platform.record_security_audit(
    p_actor uuid,p_company uuid,p_action text,p_target_type text,
    p_target_id text,p_outcome text,p_correlation uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_id uuid:=pg_catalog.gen_random_uuid(); v_time timestamptz:=pg_catalog.clock_timestamp();
BEGIN
    IF p_action NOT IN (
        'LOGIN_SUCCEEDED','LOGIN_DENIED','AUTHORIZATION_DENIED','ROLE_CHANGED',
        'FACTOR_ADDED','FACTOR_REMOVED','FACTOR_RECOVERY_STARTED','RECOVERY_CODES_REPLACED',
        'PASSWORD_CHANGED','PASSWORD_RESET','EMAIL_VERIFIED','MFA_ENROLLMENT_APPROVED',
        'SESSION_REVOKED','SESSIONS_REVOKED','STEP_UP_CREATED','STEP_UP_SUCCEEDED',
        'STEP_UP_DENIED','STEP_UP_CONSUMED','DUAL_APPROVAL_REQUESTED',
        'DUAL_APPROVAL_GRANTED','DUAL_APPROVAL_CANCELLED','DUAL_APPROVAL_EXPIRED',
        'DUAL_APPROVAL_CONSUMED','MEMBERSHIP_INVITATION_CREATED',
        'MEMBERSHIP_INVITATION_ACCEPTED','MEMBERSHIP_INVITATION_REVOKED',
        'MEMBERSHIP_SUSPENDED','MEMBERSHIP_REACTIVATED','MEMBERSHIP_REMOVED')
       OR p_target_type NOT IN ('ACCOUNT','COMPANY','MEMBERSHIP','SESSION','PERMISSION','CREDENTIAL','STEP_UP','APPROVAL','RESOURCE')
       OR p_outcome NOT IN ('SUCCEEDED','DENIED','FAILED','CANCELLED','EXPIRED','CONSUMED')
       OR p_correlation IS NULL
       OR (p_target_id IS NOT NULL AND (pg_catalog.length(p_target_id)>128 OR p_target_id !~ '^[A-Za-z0-9._:-]{1,128}$'))
       OR (p_actor IS NOT NULL AND NOT EXISTS(SELECT 1 FROM platform.accounts WHERE id=p_actor))
       OR (p_company IS NOT NULL AND NOT EXISTS(SELECT 1 FROM platform.auth_companies WHERE id=p_company))
    THEN RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid security audit event'; END IF;
    INSERT INTO platform.security_audit_events(id,actor_id,company_id,action,target_type,target_id,outcome,
        occurred_at,correlation_id,event_digest)
    VALUES(v_id,p_actor,p_company,p_action,p_target_type,p_target_id,p_outcome,v_time,p_correlation,
        pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(pg_catalog.jsonb_build_array(
            v_id,p_actor,p_company,p_action,p_target_type,p_target_id,p_outcome,v_time,p_correlation)::text,'UTF8')),'hex'));
    RETURN v_id;
END;
$$;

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
      AND c.status='ACTIVE' AND c.entitled AND c.hostname=s.hostname AND c.security_version=s.company_version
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

CREATE OR REPLACE FUNCTION platform.lock_mfa_transaction_state(p_id uuid,p_binding_hash text,p_hostname text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    PERFORM 1 FROM platform.mfa_transactions t
    JOIN platform.accounts a ON a.id=t.account_id
    JOIN platform.company_memberships m ON m.account_id=a.id AND m.company_id=t.company_id
    JOIN platform.auth_companies c ON c.id=m.company_id
    WHERE t.id=p_id AND t.binding_hash=p_binding_hash AND t.hostname=p_hostname AND c.hostname=t.hostname
      AND NOT t.completed AND pg_catalog.clock_timestamp()<t.expires_at AND t.attempts<=10
      AND a.status='ACTIVE' AND a.email_verified
      AND m.membership_status IN ('ACTIVE','PENDING_ENROLLMENT')
      AND c.status='ACTIVE' AND c.entitled AND a.security_version=t.account_version
      AND m.security_version=t.membership_version AND c.security_version=t.company_version
      AND (NOT t.initial_enrollment OR t.recovery_only OR m.membership_status='PENDING_ENROLLMENT'
          OR pg_catalog.clock_timestamp()<m.mfa_enrollment_until)
    FOR UPDATE OF a,c,m,t;
    RETURN FOUND;
END;
$$;

CREATE OR REPLACE FUNCTION platform.consume_mfa_enrollment(p_account uuid,p_company uuid) RETURNS bigint
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_version bigint;
BEGIN
    UPDATE platform.company_memberships
       SET membership_status='ACTIVE',mfa_required=true,mfa_enrolled=true,mfa_enrollment_until=NULL
     WHERE account_id=p_account AND company_id=p_company AND NOT mfa_enrolled
       AND (membership_status='PENDING_ENROLLMENT'
            OR membership_status='ACTIVE' AND pg_catalog.clock_timestamp()<mfa_enrollment_until)
     RETURNING security_version INTO v_version;
    IF v_version IS NULL THEN
        RAISE EXCEPTION USING ERRCODE='40001',MESSAGE='Enrollment approval unavailable';
    END IF;
    RETURN v_version;
END;
$$;

CREATE OR REPLACE FUNCTION platform.consume_account_token(
    p_token text,p_hostname text,p_purpose text,p_new_hash text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_account platform.accounts%ROWTYPE; v_token platform.account_tokens%ROWTYPE;
    v_registration platform.account_registrations%ROWTYPE; v_digest text; v_next_status text;
BEGIN
    IF p_purpose NOT IN ('EMAIL_VERIFY','PASSWORD_RESET','MFA_ENROLL')
       OR p_token IS NULL OR p_token !~ '^[A-Za-z0-9_-]{43}$' THEN RETURN false; END IF;
    v_digest:=pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(p_token,'UTF8')),'hex');
    SELECT a.* INTO v_account FROM platform.accounts a
    WHERE EXISTS(SELECT 1 FROM platform.account_tokens t WHERE t.account_id=a.id AND t.digest=v_digest)
    FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;
    SELECT t.* INTO v_token FROM platform.account_tokens t
    WHERE t.digest=v_digest AND t.account_id=v_account.id AND t.purpose=p_purpose
      AND t.hostname=p_hostname AND t.intended_email=v_account.normalized_email
      AND t.account_version=v_account.security_version AND t.consumed_at IS NULL
      AND pg_catalog.clock_timestamp()<t.expires_at FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;
    IF p_purpose='EMAIL_VERIFY' THEN
        IF v_account.status<>'PENDING_EMAIL' OR v_account.email_verified THEN RETURN false; END IF;
        SELECT * INTO v_registration FROM platform.account_registrations WHERE account_id=v_account.id;
        IF NOT FOUND THEN RETURN false; END IF;
        v_next_status:=CASE WHEN v_registration.manual_approval_required
            THEN 'PENDING_ADMIN_APPROVAL' ELSE 'ACTIVE' END;
        UPDATE platform.accounts SET email_verified=true,email_verified_at=clock_timestamp(),status=v_next_status
        WHERE id=v_account.id;
    ELSIF p_purpose='PASSWORD_RESET' THEN
        IF p_new_hash IS NULL OR p_new_hash NOT LIKE '$argon2id$%'
           OR NOT v_account.email_verified OR v_account.status NOT IN ('ACTIVE','PENDING_ADMIN_APPROVAL')
           OR v_account.privileged OR EXISTS(SELECT 1 FROM platform.company_memberships m
             WHERE m.account_id=v_account.id AND (m.privileged OR m.auth_role='PLATFORM_ADMIN')) THEN RETURN false; END IF;
        UPDATE platform.accounts SET password_hash=p_new_hash,security_version=security_version+1
        WHERE id=v_account.id;
    ELSE
        IF NOT v_account.email_verified OR v_account.status<>'ACTIVE' OR v_account.privileged THEN RETURN false; END IF;
        IF v_token.company_id IS NOT NULL AND NOT EXISTS(
            SELECT 1 FROM platform.auth_companies c WHERE c.id=v_token.company_id
              AND c.hostname=v_token.hostname AND c.security_version=v_token.company_version) THEN RETURN false; END IF;
        UPDATE platform.company_memberships m SET mfa_enrollment_until=clock_timestamp()+INTERVAL '15 minutes'
        FROM platform.auth_companies c WHERE m.account_id=v_account.id AND m.company_id=c.id
          AND c.hostname=p_hostname AND c.id=v_token.company_id AND c.security_version=v_token.company_version
          AND m.security_version=v_token.membership_version AND NOT m.mfa_enrolled
          AND m.membership_status='ACTIVE' AND c.status='ACTIVE' AND c.entitled
          AND NOT m.privileged AND m.auth_role<>'PLATFORM_ADMIN'
          AND NOT EXISTS(SELECT 1 FROM platform.webauthn_credentials w WHERE w.account_id=m.account_id AND w.company_id=m.company_id)
          AND NOT EXISTS(SELECT 1 FROM platform.account_totp o WHERE o.account_id=m.account_id AND o.company_id=m.company_id AND o.enabled);
        IF NOT FOUND THEN RETURN false; END IF;
    END IF;
    UPDATE platform.account_tokens SET consumed_at=clock_timestamp() WHERE digest=v_digest;
    UPDATE platform.authentication_sessions SET revoked_at=COALESCE(revoked_at,clock_timestamp())
      WHERE account_id=v_account.id;
    INSERT INTO platform.security_notifications(id,account_id,kind)
    VALUES(pg_catalog.gen_random_uuid(),v_account.id,
      CASE WHEN p_purpose='PASSWORD_RESET' THEN 'PASSWORD_RESET'
           WHEN p_purpose='MFA_ENROLL' THEN 'MFA_ENROLLMENT_APPROVED'
           WHEN v_next_status='PENDING_ADMIN_APPROVAL' THEN 'EMAIL_VERIFIED_PENDING_APPROVAL'
           ELSE 'EMAIL_VERIFIED' END);
    RETURN true;
END;
$$;

CREATE FUNCTION platform.create_company_invitation(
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
      WHERE c.id=p_company AND c.hostname=p_hostname AND c.status='ACTIVE' AND c.entitled FOR UPDATE;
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

CREATE FUNCTION platform.revoke_company_invitation(
    p_session uuid,p_actor uuid,p_company uuid,p_hostname text,p_invitation uuid,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    IF p_invitation IS NULL OR p_correlation IS NULL
       OR NOT platform.authorize_company_session(p_session,p_actor,p_company,p_hostname,'company.members.invite')
    THEN RETURN false; END IF;
    UPDATE platform.company_invitations SET status='REVOKED',revoked_at=clock_timestamp()
      WHERE id=p_invitation AND company_id=p_company AND hostname=p_hostname
        AND status='PENDING' AND clock_timestamp()<expires_at;
    IF NOT FOUND THEN RETURN false; END IF;
    PERFORM platform.record_security_audit(p_actor,p_company,'MEMBERSHIP_INVITATION_REVOKED',
        'MEMBERSHIP',p_invitation::text,'SUCCEEDED',p_correlation);
    RETURN true;
END;
$$;

CREATE FUNCTION platform.accept_company_invitation(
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
    IF NOT FOUND OR v_company_row.status<>'ACTIVE' OR NOT v_company_row.entitled THEN RETURN false; END IF;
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

CREATE FUNCTION platform.company_membership_transition_digest(
    p_company uuid,p_target uuid,p_permission text,p_operation text,p_expected text,p_requested text)
RETURNS text LANGUAGE plpgsql IMMUTABLE STRICT SET search_path=pg_catalog AS $$
DECLARE v_bytes bytea:=''::bytea; v_value text; v_encoded bytea;
BEGIN
    FOREACH v_value IN ARRAY ARRAY[p_permission,'MEMBERSHIP',p_target::text] LOOP
        v_encoded:=pg_catalog.convert_to(v_value,'UTF8');
        v_bytes:=v_bytes||pg_catalog.int4send(pg_catalog.octet_length(v_encoded))||v_encoded;
    END LOOP;
    v_bytes:=v_bytes||pg_catalog.int4send(4);
    FOREACH v_value IN ARRAY ARRAY[
        'companyId',p_company::text,'currentStatus',p_expected,
        'operation',p_operation,'requestedStatus',p_requested] LOOP
        v_encoded:=pg_catalog.convert_to(v_value,'UTF8');
        v_bytes:=v_bytes||pg_catalog.int4send(pg_catalog.octet_length(v_encoded))||v_encoded;
    END LOOP;
    RETURN pg_catalog.encode(pg_catalog.sha256(v_bytes),'hex');
END;
$$;

CREATE FUNCTION platform.transition_company_membership(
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
      WHERE id=p_company AND hostname=p_hostname AND status='ACTIVE' AND entitled FOR UPDATE;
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
      WHERE id=p_company AND hostname=p_hostname AND status='ACTIVE' AND entitled FOR UPDATE;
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

REVOKE ALL ON platform.company_invitations,platform.company_invitation_outbox FROM PUBLIC,hich_runtime;
GRANT SELECT (id,company_id,target_email,target_account_id,target_role,inviter_account_id,idempotency_digest,
    status,created_at,expires_at,accepted_at,revoked_at)
    ON platform.company_invitations TO hich_runtime;
REVOKE ALL ON FUNCTION platform.create_company_invitation(uuid,uuid,uuid,uuid,text,text,text,text,text,uuid),
    platform.revoke_company_invitation(uuid,uuid,uuid,text,uuid,uuid),
    platform.accept_company_invitation(text,uuid,bigint,text,uuid),
    platform.transition_company_membership(uuid,uuid,uuid,text,uuid,text,text,text,uuid,text,uuid),
    platform.company_membership_transition_digest(uuid,uuid,text,text,text,text)
    FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.create_company_invitation(uuid,uuid,uuid,uuid,text,text,text,text,text,uuid),
    platform.revoke_company_invitation(uuid,uuid,uuid,text,uuid,uuid),
    platform.accept_company_invitation(text,uuid,bigint,text,uuid),
    platform.transition_company_membership(uuid,uuid,uuid,text,uuid,text,text,text,uuid,text,uuid)
    TO hich_runtime;
REVOKE ALL ON FUNCTION platform.company_membership_transition_digest(uuid,uuid,text,text,text,text)
    FROM hich_runtime;
