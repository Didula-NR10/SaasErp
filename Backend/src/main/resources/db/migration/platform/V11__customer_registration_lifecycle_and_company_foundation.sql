-- Customer lifecycle, prospective registration policy, and company identity.
-- Existing identities are preserved in a restricted state; this migration
-- never activates a pending or disabled account.

ALTER TABLE platform.accounts ADD COLUMN email_verified_at timestamptz;
UPDATE platform.accounts SET email_verified_at=created_at
WHERE email_verified AND email_verified_at IS NULL;

ALTER TABLE platform.accounts DROP CONSTRAINT accounts_status_check;
DROP TRIGGER account_security_changed ON platform.accounts;
ALTER TABLE platform.accounts ALTER COLUMN status TYPE varchar(32);
CREATE TRIGGER account_security_changed
    BEFORE UPDATE OF status, normalized_email, email_verified, mfa_required, privileged
    ON platform.accounts FOR EACH ROW EXECUTE FUNCTION platform.bump_auth_security_version();
UPDATE platform.accounts SET status=CASE
    WHEN status='PENDING' AND email_verified THEN 'PENDING_ADMIN_APPROVAL'
    WHEN status='PENDING' THEN 'PENDING_EMAIL'
    WHEN status='DISABLED' THEN 'SUSPENDED'
    ELSE status
END;
ALTER TABLE platform.accounts ADD CONSTRAINT accounts_status_check
    CHECK (status IN ('PENDING_EMAIL','PENDING_ADMIN_APPROVAL','ACTIVE','REJECTED','SUSPENDED','CLOSED'));
ALTER TABLE platform.accounts ALTER COLUMN status SET DEFAULT 'PENDING_EMAIL';
ALTER TABLE platform.accounts ADD CONSTRAINT accounts_email_verification_state_check
    CHECK (email_verified = (email_verified_at IS NOT NULL));

CREATE TABLE platform.registration_policy_history (
    version bigint PRIMARY KEY CHECK (version > 0),
    manual_approval_required boolean NOT NULL,
    actor_id uuid REFERENCES platform.accounts(id),
    changed_at timestamptz NOT NULL,
    correlation_id uuid NOT NULL,
    change_kind varchar(16) NOT NULL CHECK (change_kind IN ('BOOTSTRAP','CHANGE')),
    previous_manual_approval_required boolean,
    idempotency_digest char(64) CHECK (idempotency_digest IS NULL OR idempotency_digest ~ '^[0-9a-f]{64}$'),
    CHECK ((change_kind='BOOTSTRAP' AND version=1 AND actor_id IS NULL
            AND previous_manual_approval_required IS NULL)
        OR (change_kind='CHANGE' AND version>1 AND actor_id IS NOT NULL
            AND previous_manual_approval_required IS NOT NULL))
);
CREATE UNIQUE INDEX registration_policy_history_idempotency_idx
    ON platform.registration_policy_history(actor_id,idempotency_digest)
    WHERE actor_id IS NOT NULL AND idempotency_digest IS NOT NULL;
CREATE FUNCTION platform.reject_registration_policy_history_mutation() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
    RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Registration policy history is append-only';
END;
$$;
CREATE TRIGGER registration_policy_history_immutable
    BEFORE UPDATE OR DELETE ON platform.registration_policy_history
    FOR EACH ROW EXECUTE FUNCTION platform.reject_registration_policy_history_mutation();
INSERT INTO platform.registration_policy_history(
    version,manual_approval_required,actor_id,changed_at,correlation_id,change_kind)
VALUES (1,true,NULL,clock_timestamp(),gen_random_uuid(),'BOOTSTRAP');

CREATE TABLE platform.registration_policy (
    singleton boolean PRIMARY KEY DEFAULT true CHECK (singleton),
    manual_approval_required boolean NOT NULL,
    version bigint NOT NULL REFERENCES platform.registration_policy_history(version),
    updated_at timestamptz NOT NULL,
    updated_by uuid REFERENCES platform.accounts(id),
    CHECK ((version=1 AND updated_by IS NULL) OR (version>1 AND updated_by IS NOT NULL))
);
INSERT INTO platform.registration_policy(singleton,manual_approval_required,version,updated_at,updated_by)
VALUES (true,true,1,clock_timestamp(),NULL);

CREATE TABLE platform.account_registrations (
    account_id uuid PRIMARY KEY REFERENCES platform.accounts(id),
    policy_version bigint NOT NULL REFERENCES platform.registration_policy_history(version),
    manual_approval_required boolean NOT NULL,
    registered_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE FUNCTION platform.reject_account_registration_mutation() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
    RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Registration policy snapshots are immutable';
END;
$$;
CREATE TRIGGER account_registrations_immutable
    BEFORE UPDATE OR DELETE ON platform.account_registrations
    FOR EACH ROW EXECUTE FUNCTION platform.reject_account_registration_mutation();
INSERT INTO platform.account_registrations(account_id,policy_version,manual_approval_required,registered_at)
SELECT id,1,true,created_at FROM platform.accounts;

CREATE TABLE platform.account_lifecycle_decisions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id uuid REFERENCES platform.accounts(id),
    account_id uuid NOT NULL REFERENCES platform.accounts(id),
    action varchar(24) NOT NULL CHECK (action IN ('APPROVED','REJECTED','SUSPENDED','REACTIVATED')),
    expected_version bigint NOT NULL CHECK (expected_version > 0),
    resulting_version bigint NOT NULL CHECK (resulting_version > expected_version),
    reason_code varchar(48) NOT NULL CHECK (reason_code ~ '^[A-Z][A-Z0-9_]{1,47}$'),
    idempotency_digest char(64) CHECK (idempotency_digest IS NULL OR idempotency_digest ~ '^[0-9a-f]{64}$'),
    correlation_id uuid NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE UNIQUE INDEX account_lifecycle_decision_idempotency_idx
    ON platform.account_lifecycle_decisions(actor_id,idempotency_digest)
    WHERE actor_id IS NOT NULL AND idempotency_digest IS NOT NULL;
CREATE INDEX account_lifecycle_decision_account_idx
    ON platform.account_lifecycle_decisions(account_id,occurred_at DESC);
CREATE FUNCTION platform.reject_account_lifecycle_decision_mutation() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
    RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Account lifecycle decisions are append-only';
END;
$$;
CREATE TRIGGER account_lifecycle_decisions_immutable
    BEFORE UPDATE OR DELETE ON platform.account_lifecycle_decisions
    FOR EACH ROW EXECUTE FUNCTION platform.reject_account_lifecycle_decision_mutation();

CREATE TABLE platform.customer_profiles (
    account_id uuid PRIMARY KEY REFERENCES platform.accounts(id),
    display_name varchar(120) NOT NULL DEFAULT '',
    phone varchar(32),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    version bigint NOT NULL DEFAULT 1 CHECK (version > 0),
    CHECK (display_name = btrim(display_name) AND length(display_name) <= 120),
    CHECK (phone IS NULL OR phone ~ '^[+0-9(). -]{3,32}$')
);

-- A company has one authoritative UUID: auth_companies.id. This one-to-one
-- profile stores platform-owned business details; memberships remain the
-- sole ownership/authority relation.
CREATE TABLE platform.company_profiles (
    company_id uuid PRIMARY KEY REFERENCES platform.auth_companies(id),
    business_name varchar(160) NOT NULL,
    contact_email varchar(254) NOT NULL,
    contact_phone varchar(32),
    address_line1 varchar(160) NOT NULL,
    address_line2 varchar(160),
    city varchar(120) NOT NULL,
    region varchar(120),
    postal_code varchar(32),
    country_code char(2) NOT NULL CHECK (country_code ~ '^[A-Z]{2}$'),
    currency_code char(3) NOT NULL CHECK (currency_code ~ '^[A-Z]{3}$'),
    timezone varchar(64) NOT NULL,
    subdomain varchar(63) NOT NULL UNIQUE
        CHECK (subdomain ~ '^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$'),
    administrative_status varchar(16) NOT NULL DEFAULT 'PENDING'
        CHECK (administrative_status IN ('PENDING','ACTIVE','SUSPENDED','CLOSED')),
    version bigint NOT NULL DEFAULT 1 CHECK (version > 0),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TABLE platform.company_subdomain_reservations (
    label varchar(63) PRIMARY KEY
        CHECK (label ~ '^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$'),
    company_id uuid UNIQUE REFERENCES platform.auth_companies(id),
    state varchar(16) NOT NULL CHECK (state IN ('RESERVED','ACTIVE','HELD')),
    reserved_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK ((state='HELD' AND company_id IS NULL) OR (state<>'HELD' AND company_id IS NOT NULL))
);
CREATE TABLE platform.company_lifecycle_decisions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id uuid REFERENCES platform.accounts(id),
    company_id uuid NOT NULL REFERENCES platform.auth_companies(id),
    action varchar(24) NOT NULL CHECK (action IN ('SUSPENDED','REACTIVATED')),
    expected_version bigint NOT NULL CHECK (expected_version > 0),
    resulting_version bigint NOT NULL CHECK (resulting_version > expected_version),
    reason_code varchar(48) NOT NULL CHECK (reason_code ~ '^[A-Z][A-Z0-9_]{1,47}$'),
    correlation_id uuid NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE FUNCTION platform.reject_company_lifecycle_decision_mutation() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
    RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Company lifecycle decisions are append-only';
END;
$$;
CREATE TRIGGER company_lifecycle_decisions_immutable
    BEFORE UPDATE OR DELETE ON platform.company_lifecycle_decisions
    FOR EACH ROW EXECUTE FUNCTION platform.reject_company_lifecycle_decision_mutation();

-- Add exact platform permissions without granting billing, support or ERP data.
INSERT INTO platform.authorization_permissions(scope,code) VALUES
    ('PLATFORM','platform.accounts.approve'),
    ('PLATFORM','platform.accounts.reject'),
    ('PLATFORM','platform.accounts.approve.bulk'),
    ('PLATFORM','platform.accounts.suspend'),
    ('PLATFORM','platform.accounts.reactivate'),
    ('PLATFORM','platform.registration.policy.read'),
    ('PLATFORM','platform.registration.policy.manage'),
    ('PLATFORM','platform.companies.create'),
    ('PLATFORM','platform.companies.update'),
    ('PLATFORM','platform.companies.suspend'),
    ('PLATFORM','platform.companies.reactivate');
SELECT pg_catalog.set_config('hich.security.actor_id','00000000-0000-0000-0000-000000000000',true);
INSERT INTO platform.authorization_role_permissions(scope,role_code,permission_code) VALUES
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.accounts.approve'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.accounts.reject'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.accounts.approve.bulk'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.registration.policy.read'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.registration.policy.manage'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.companies.create'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.companies.update'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.companies.suspend'),
    ('PLATFORM','PLATFORM_SUPER_ADMIN','platform.companies.reactivate'),
    ('PLATFORM','PLATFORM_ADMIN','platform.accounts.approve'),
    ('PLATFORM','PLATFORM_ADMIN','platform.accounts.reject'),
    ('PLATFORM','PLATFORM_ADMIN','platform.accounts.suspend'),
    ('PLATFORM','PLATFORM_ADMIN','platform.accounts.reactivate'),
    ('PLATFORM','PLATFORM_ADMIN','platform.registration.policy.read'),
    ('PLATFORM','PLATFORM_ADMIN','platform.companies.create'),
    ('PLATFORM','PLATFORM_ADMIN','platform.companies.update');

-- Extend the append-only audit vocabulary with explicit lifecycle decisions.
ALTER TABLE platform.security_audit_events DROP CONSTRAINT security_audit_events_action_check;
ALTER TABLE platform.security_audit_events ADD CONSTRAINT security_audit_events_action_check
    CHECK (action IN (
        'LOGIN_SUCCEEDED','LOGIN_DENIED','AUTHORIZATION_DENIED','ROLE_CHANGED',
        'FACTOR_ADDED','FACTOR_REMOVED','FACTOR_RECOVERY_STARTED','RECOVERY_CODES_REPLACED',
        'PASSWORD_CHANGED','PASSWORD_RESET','EMAIL_VERIFIED','MFA_ENROLLMENT_APPROVED',
        'SESSION_REVOKED','SESSIONS_REVOKED','STEP_UP_CREATED','STEP_UP_SUCCEEDED',
        'STEP_UP_DENIED','STEP_UP_CONSUMED','DUAL_APPROVAL_REQUESTED',
        'DUAL_APPROVAL_GRANTED','DUAL_APPROVAL_CANCELLED','DUAL_APPROVAL_EXPIRED',
        'DUAL_APPROVAL_CONSUMED','REGISTRATION_POLICY_CHANGED','ACCOUNT_APPROVED',
        'ACCOUNT_REJECTED','ACCOUNT_SUSPENDED','ACCOUNT_REACTIVATED',
        'COMPANY_REGISTERED','COMPANY_SUSPENDED','COMPANY_REACTIVATED'));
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
        'DUAL_APPROVAL_CONSUMED','REGISTRATION_POLICY_CHANGED','ACCOUNT_APPROVED',
        'ACCOUNT_REJECTED','ACCOUNT_SUSPENDED','ACCOUNT_REACTIVATED',
        'COMPANY_REGISTERED','COMPANY_SUSPENDED','COMPANY_REACTIVATED')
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

CREATE OR REPLACE FUNCTION platform.audit_authorization_change() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_actor_setting text; v_actor uuid; v_role text; v_permission text;
BEGIN
    v_actor_setting := current_setting('hich.security.actor_id',true);
    IF v_actor_setting IS NULL OR v_actor_setting='' THEN
        RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Role changes require an attributed actor';
    ELSIF v_actor_setting <> '00000000-0000-0000-0000-000000000000' THEN
        BEGIN
            v_actor := v_actor_setting::uuid;
        EXCEPTION WHEN invalid_text_representation THEN
            RAISE EXCEPTION USING ERRCODE='42501', MESSAGE='Role changes require an attributed actor';
        END;
    END IF;
    IF TG_TABLE_NAME='platform_account_roles' THEN
        v_role := COALESCE(NEW.role_code,OLD.role_code);
        PERFORM platform.record_security_audit(v_actor,NULL,'ROLE_CHANGED','ACCOUNT',
            COALESCE(NEW.account_id,OLD.account_id)::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
    ELSE
        v_role := COALESCE(NEW.role_code,OLD.role_code);
        v_permission := COALESCE(NEW.permission_code,OLD.permission_code);
        PERFORM platform.record_security_audit(v_actor,NULL,'ROLE_CHANGED','PERMISSION',
            COALESCE(NEW.scope,OLD.scope)||':'||v_role||':'||v_permission,
            'SUCCEEDED',pg_catalog.gen_random_uuid());
    END IF;
    RETURN COALESCE(NEW,OLD);
END;
$$;

CREATE OR REPLACE FUNCTION platform.register_customer(
    p_id uuid,p_email text,p_password_hash text,p_hostname text,
    p_token_digest text,p_encrypted_delivery text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_policy platform.registration_policy%ROWTYPE; v_account uuid;
BEGIN
    IF p_id IS NULL OR p_email IS NULL OR p_email !~ '^[^[:space:]@]+@[^[:space:]@]+$'
       OR p_password_hash IS NULL OR p_password_hash NOT LIKE '$argon2id$%'
       OR p_hostname IS NULL OR p_hostname !~ '^[a-z0-9]+([.-][a-z0-9]+)*$'
       OR ((p_token_digest IS NULL) <> (p_encrypted_delivery IS NULL))
       OR (p_token_digest IS NOT NULL AND p_token_digest !~ '^[0-9a-f]{64}$')
       OR (p_encrypted_delivery IS NOT NULL AND pg_catalog.octet_length(p_encrypted_delivery)>8192)
    THEN RETURN false; END IF;
    SELECT * INTO v_policy FROM platform.registration_policy WHERE singleton FOR SHARE;
    IF NOT FOUND OR v_policy.version < 1 THEN
        RAISE EXCEPTION USING ERRCODE='55000', MESSAGE='Registration policy unavailable';
    END IF;
    INSERT INTO platform.accounts(id,normalized_email,password_hash,status,email_verified)
    VALUES(p_id,p_email,p_password_hash,'PENDING_EMAIL',false)
    ON CONFLICT(normalized_email) DO NOTHING
    RETURNING id INTO v_account;
    IF v_account IS NULL THEN RETURN false; END IF;
    INSERT INTO platform.account_registrations(account_id,policy_version,manual_approval_required)
    VALUES(v_account,v_policy.version,v_policy.manual_approval_required);
    IF p_token_digest IS NOT NULL THEN
        INSERT INTO platform.account_tokens(
            digest,account_id,purpose,hostname,intended_email,account_version)
        SELECT p_token_digest,a.id,'EMAIL_VERIFY',p_hostname,a.normalized_email,a.security_version
        FROM platform.accounts a WHERE a.id=v_account;
        INSERT INTO platform.security_notifications(
            id,account_id,kind,encrypted_delivery,delivery_hostname,recipient_email)
        VALUES(pg_catalog.gen_random_uuid(),v_account,'EMAIL_VERIFY',p_encrypted_delivery,p_hostname,p_email);
    END IF;
    RETURN true;
END;
$$;

CREATE OR REPLACE FUNCTION platform.consume_account_token(
    p_token text,p_hostname text,p_purpose text,p_new_hash text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_account platform.accounts%ROWTYPE; v_token platform.account_tokens%ROWTYPE;
    v_registration platform.account_registrations%ROWTYPE; v_digest text; v_next_status text;
BEGIN
    IF p_purpose NOT IN ('EMAIL_VERIFY','PASSWORD_RESET','MFA_ENROLL')
       OR p_token IS NULL OR p_token !~ '^[A-Za-z0-9_-]{43}$'
    THEN RETURN false; END IF;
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
             WHERE m.account_id=v_account.id AND (m.privileged OR m.auth_role='PLATFORM_ADMIN'))
        THEN RETURN false; END IF;
        UPDATE platform.accounts
        SET password_hash=p_new_hash,security_version=security_version+1
        WHERE id=v_account.id;
    ELSE
        IF NOT v_account.email_verified OR v_account.status<>'ACTIVE' OR v_account.privileged THEN RETURN false; END IF;
        IF v_token.company_id IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM platform.auth_companies c WHERE c.id=v_token.company_id
              AND c.hostname=v_token.hostname AND c.security_version=v_token.company_version)
        THEN RETURN false; END IF;
        UPDATE platform.company_memberships m SET mfa_enrollment_until=clock_timestamp()+INTERVAL '15 minutes'
        FROM platform.auth_companies c WHERE m.account_id=v_account.id AND m.company_id=c.id
          AND c.hostname=p_hostname AND c.id=v_token.company_id AND c.security_version=v_token.company_version
          AND m.security_version=v_token.membership_version AND NOT m.mfa_enrolled AND m.active
          AND c.status='ACTIVE' AND c.entitled AND NOT m.privileged AND m.auth_role<>'PLATFORM_ADMIN'
          AND NOT EXISTS(SELECT 1 FROM platform.webauthn_credentials w
            WHERE w.account_id=m.account_id AND w.company_id=m.company_id)
          AND NOT EXISTS(SELECT 1 FROM platform.account_totp o
            WHERE o.account_id=m.account_id AND o.company_id=m.company_id AND o.enabled);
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

CREATE FUNCTION platform.decide_customer_registration(
    p_session uuid,p_actor uuid,p_binding_digest text,p_hostname text,p_account uuid,
    p_expected_version bigint,p_action text,p_reason_code text,p_idempotency_digest text,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_account platform.accounts%ROWTYPE; v_existing platform.account_lifecycle_decisions%ROWTYPE;
    v_permission text; v_action text; v_new_status text; v_new_version bigint;
BEGIN
    IF p_session IS NULL OR p_actor IS NULL OR p_binding_digest IS NULL
       OR p_hostname IS DISTINCT FROM 'admin.hich.com' OR p_account IS NULL
       OR p_expected_version IS NULL OR p_expected_version<1
       OR p_action NOT IN ('APPROVE','REJECT','SUSPEND','REACTIVATE')
       OR p_reason_code IS NULL OR p_reason_code !~ '^[A-Z][A-Z0-9_]{1,47}$'
       OR p_idempotency_digest IS NULL OR p_idempotency_digest !~ '^[0-9a-f]{64}$'
       OR p_correlation IS NULL
    THEN RETURN false; END IF;
    v_permission:=CASE p_action
        WHEN 'APPROVE' THEN 'platform.accounts.approve'
        WHEN 'REJECT' THEN 'platform.accounts.reject'
        WHEN 'SUSPEND' THEN 'platform.accounts.suspend'
        ELSE 'platform.accounts.reactivate' END;
    IF NOT platform.authorize_platform_session(
        p_session,p_actor,p_binding_digest,p_hostname,v_permission) THEN RETURN false; END IF;
    SELECT * INTO v_existing FROM platform.account_lifecycle_decisions
    WHERE actor_id=p_actor AND idempotency_digest=p_idempotency_digest FOR UPDATE;
    IF FOUND THEN
        RETURN v_existing.account_id=p_account AND v_existing.expected_version=p_expected_version
          AND v_existing.action=CASE p_action WHEN 'APPROVE' THEN 'APPROVED' WHEN 'REJECT' THEN 'REJECTED'
                WHEN 'SUSPEND' THEN 'SUSPENDED' ELSE 'REACTIVATED' END
          AND v_existing.reason_code=p_reason_code;
    END IF;
    SELECT * INTO v_account FROM platform.accounts WHERE id=p_account FOR UPDATE;
    IF NOT FOUND OR v_account.security_version<>p_expected_version THEN RETURN false; END IF;
    IF p_action IN ('APPROVE','REJECT') THEN
        IF v_account.status<>'PENDING_ADMIN_APPROVAL' OR NOT v_account.email_verified
            OR v_account.email_verified_at IS NULL THEN RETURN false; END IF;
        v_new_status:=CASE p_action WHEN 'APPROVE' THEN 'ACTIVE' ELSE 'REJECTED' END;
        v_action:=CASE p_action WHEN 'APPROVE' THEN 'APPROVED' ELSE 'REJECTED' END;
    ELSIF p_action='SUSPEND' THEN
        IF v_account.status<>'ACTIVE' THEN RETURN false; END IF;
        v_new_status:='SUSPENDED';v_action:='SUSPENDED';
    ELSE
        IF v_account.status<>'SUSPENDED' OR NOT v_account.email_verified
           OR NOT EXISTS(SELECT 1 FROM platform.account_lifecycle_decisions d
             WHERE d.account_id=p_account AND d.action='SUSPENDED')
        THEN RETURN false; END IF;
        v_new_status:='ACTIVE';v_action:='REACTIVATED';
    END IF;
    UPDATE platform.accounts SET status=v_new_status WHERE id=p_account
    RETURNING security_version INTO v_new_version;
    UPDATE platform.authentication_sessions SET revoked_at=COALESCE(revoked_at,clock_timestamp())
      WHERE account_id=p_account;
    INSERT INTO platform.account_lifecycle_decisions(
        actor_id,account_id,action,expected_version,resulting_version,reason_code,idempotency_digest,correlation_id)
    VALUES(p_actor,p_account,v_action,p_expected_version,v_new_version,p_reason_code,p_idempotency_digest,p_correlation);
    PERFORM platform.record_security_audit(p_actor,NULL,
        CASE v_action WHEN 'APPROVED' THEN 'ACCOUNT_APPROVED' WHEN 'REJECTED' THEN 'ACCOUNT_REJECTED'
             WHEN 'SUSPENDED' THEN 'ACCOUNT_SUSPENDED' ELSE 'ACCOUNT_REACTIVATED' END,
        'ACCOUNT',p_account::text,'SUCCEEDED',p_correlation);
    INSERT INTO platform.security_notifications(id,account_id,kind)
    VALUES(pg_catalog.gen_random_uuid(),p_account,
        CASE v_action WHEN 'APPROVED' THEN 'ACCOUNT_APPROVED' WHEN 'REJECTED' THEN 'ACCOUNT_REJECTED'
             WHEN 'SUSPENDED' THEN 'ACCOUNT_SUSPENDED' ELSE 'ACCOUNT_REACTIVATED' END);
    RETURN true;
END;
$$;

REVOKE ALL ON platform.registration_policy,platform.registration_policy_history,
    platform.account_registrations,platform.account_lifecycle_decisions,platform.customer_profiles,
    platform.company_profiles,platform.company_subdomain_reservations,platform.company_lifecycle_decisions
    FROM PUBLIC,hich_runtime;
GRANT SELECT ON platform.account_registrations,platform.customer_profiles,
    platform.company_profiles TO hich_runtime;
REVOKE INSERT ON platform.accounts FROM hich_runtime;
GRANT EXECUTE ON FUNCTION platform.register_customer(uuid,text,text,text,text,text),
    platform.consume_account_token(text,text,text,text),
    platform.decide_customer_registration(uuid,uuid,text,text,uuid,bigint,text,text,text,uuid)
    TO hich_runtime;
REVOKE ALL ON FUNCTION platform.register_customer(uuid,text,text,text,text,text),
    platform.consume_account_token(text,text,text,text),
    platform.decide_customer_registration(uuid,uuid,text,text,uuid,bigint,text,text,text,uuid)
    FROM PUBLIC;

CREATE FUNCTION platform.customer_registration_policy() RETURNS TABLE(
    manual_approval_required boolean,version bigint,updated_at timestamptz,updated_by uuid)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    RETURN QUERY SELECT p.manual_approval_required,p.version,p.updated_at,p.updated_by
    FROM platform.registration_policy p WHERE p.singleton;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Registration policy unavailable'; END IF;
END;
$$;
REVOKE ALL ON FUNCTION platform.customer_registration_policy() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.customer_registration_policy() TO hich_runtime;

-- No policy mutation function is granted until platform-scoped fresh step-up
-- authorization is implemented. No admin API may bypass this prerequisite.
