-- Trusted first-administrator bootstrap and platform session foundations.

CREATE TABLE platform.platform_bootstrap_authorizations (
    id uuid PRIMARY KEY,
    token_digest char(64) NOT NULL UNIQUE CHECK(token_digest ~ '^[0-9a-f]{64}$'),
    purpose varchar(32) NOT NULL DEFAULT 'FIRST_ADMIN_BOOTSTRAP'
        CHECK(purpose='FIRST_ADMIN_BOOTSTRAP'),
    status varchar(16) NOT NULL DEFAULT 'PENDING'
        CHECK(status IN ('PENDING','CONSUMED','EXPIRED','REVOKED')),
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz,
    account_id uuid REFERENCES platform.accounts(id),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK(expires_at>created_at),
    CHECK((status='CONSUMED')=(consumed_at IS NOT NULL)),
    CHECK((status='CONSUMED')=(account_id IS NOT NULL))
);
CREATE UNIQUE INDEX platform_bootstrap_only_pending_idx
    ON platform.platform_bootstrap_authorizations(purpose)
    WHERE status='PENDING';

CREATE TABLE platform.platform_admin_invitations (
    id uuid PRIMARY KEY,
    account_id uuid REFERENCES platform.accounts(id),
    target_email varchar(254) COLLATE "C" NOT NULL
        CHECK(target_email=lower(btrim(target_email)) AND target_email ~ '^[^[:space:]@]+@[^[:space:]@]+$'),
    role_code varchar(32) NOT NULL CHECK(role_code IN ('PLATFORM_ADMIN','PLATFORM_SUPPORT_OFFICER',
        'PLATFORM_BILLING_OFFICER','PLATFORM_TECHNICAL_OPERATOR','PLATFORM_AUDITOR')),
    inviter_account_id uuid NOT NULL REFERENCES platform.accounts(id),
    token_digest char(64) NOT NULL UNIQUE CHECK(token_digest ~ '^[0-9a-f]{64}$'),
    idempotency_digest char(64) NOT NULL CHECK(idempotency_digest ~ '^[0-9a-f]{64}$'),
    status varchar(16) NOT NULL DEFAULT 'PENDING'
        CHECK(status IN ('PENDING','ACCEPTED','REVOKED','EXPIRED')),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz,
    CHECK(expires_at>created_at),
    UNIQUE(inviter_account_id,idempotency_digest)
);
CREATE UNIQUE INDEX platform_admin_invitation_pending_email_idx
    ON platform.platform_admin_invitations(target_email) WHERE status='PENDING';

CREATE TABLE platform.platform_admin_credentials (
    id uuid PRIMARY KEY,
    account_id uuid NOT NULL REFERENCES platform.accounts(id),
    credential_id_digest char(64) NOT NULL UNIQUE CHECK(credential_id_digest ~ '^[0-9a-f]{64}$'),
    public_key_cose bytea NOT NULL,
    attestation_evidence_digest char(64) NOT NULL CHECK(attestation_evidence_digest ~ '^[0-9a-f]{64}$'),
    attestation_format varchar(32) NOT NULL,
    uv_verified boolean NOT NULL DEFAULT false,
    backup_eligible boolean NOT NULL DEFAULT false,
    backup_state boolean NOT NULL DEFAULT false,
    hardware_assured boolean NOT NULL DEFAULT false,
    signature_count bigint NOT NULL DEFAULT 0 CHECK(signature_count>=0),
    aaguid uuid,
    status varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK(status IN ('ACTIVE','REVOKED','REPLACED')),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    last_used_at timestamptz,
    revoked_at timestamptz,
    CHECK(hardware_assured=uv_verified),
    CHECK(attestation_format<>'none')
);
CREATE INDEX platform_admin_credentials_account_idx
    ON platform.platform_admin_credentials(account_id,status);

CREATE TABLE platform.platform_step_up_authorizations (
    id uuid PRIMARY KEY,
    platform_session_id uuid NOT NULL REFERENCES platform.platform_administrator_sessions(id),
    account_id uuid NOT NULL REFERENCES platform.accounts(id),
    permission_code varchar(96) NOT NULL,
    target_type varchar(16) NOT NULL CHECK(target_type IN ('ACCOUNT','PERMISSION','RESOURCE','ANNOUNCEMENT','SUPPORT_TICKET')),
    target_id varchar(128) NOT NULL CHECK(target_id ~ '^[A-Za-z0-9._:-]{1,128}$'),
    details_digest char(64) NOT NULL CHECK(details_digest ~ '^[0-9a-f]{64}$'),
    challenge_options text NOT NULL CHECK(octet_length(challenge_options)<=65536),
    verified_at timestamptz,
    consumed_at timestamptz,
    expires_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK(expires_at>created_at)
);

CREATE TABLE platform.platform_dual_approvals (
    id uuid PRIMARY KEY,
    permission_code varchar(96) NOT NULL,
    target_type varchar(16) NOT NULL,
    target_id varchar(128) NOT NULL,
    details_digest char(64) NOT NULL,
    requester_id uuid NOT NULL REFERENCES platform.accounts(id),
    requester_session_id uuid NOT NULL REFERENCES platform.platform_administrator_sessions(id),
    requester_step_up_id uuid NOT NULL REFERENCES platform.platform_step_up_authorizations(id),
    approver_id uuid REFERENCES platform.accounts(id),
    approver_session_id uuid REFERENCES platform.platform_administrator_sessions(id),
    approver_step_up_id uuid REFERENCES platform.platform_step_up_authorizations(id),
    idempotency_digest char(64) NOT NULL,
    status varchar(16) NOT NULL DEFAULT 'REQUESTED'
        CHECK(status IN ('REQUESTED','APPROVED','CONSUMED','CANCELLED','EXPIRED')),
    expires_at timestamptz NOT NULL,
    approved_at timestamptz,
    consumed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE(requester_id,idempotency_digest),
    CHECK((approver_id IS NULL)=(approver_session_id IS NULL)),
    CHECK((approver_id IS NULL)=(approver_step_up_id IS NULL)),
    CHECK(status<>'APPROVED' OR approver_id IS NOT NULL),
    CHECK(requester_id<>approver_id)
);

CREATE FUNCTION platform.initiate_first_administrator_bootstrap(
 p_id uuid,p_token_digest text,p_expires_at timestamptz,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF p_id IS NULL OR p_token_digest IS NULL OR p_token_digest!~'^[0-9a-f]{64}$'
    OR p_expires_at IS NULL OR p_expires_at<=clock_timestamp()
    OR p_correlation IS NULL THEN RETURN false; END IF;
 IF EXISTS(SELECT 1 FROM platform.platform_account_roles WHERE role_code='PLATFORM_SUPER_ADMIN' AND active)
    OR EXISTS(SELECT 1 FROM platform.platform_bootstrap_authorizations WHERE status='PENDING')
 THEN RETURN false; END IF;
 INSERT INTO platform.platform_bootstrap_authorizations(id,token_digest,expires_at)
 VALUES(p_id,p_token_digest,p_expires_at);
 PERFORM platform.record_security_audit(NULL,NULL,'ROLE_CHANGED','ACCOUNT',
   p_id::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

CREATE FUNCTION platform.complete_first_administrator_bootstrap(
 p_token_digest text,p_account uuid,p_email text,p_password_hash text,
 p_credential_id_digest text,p_public_key_cose bytea,p_attestation_digest text,
 p_attestation_format text,p_aaguid uuid,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_authorization platform.platform_bootstrap_authorizations%ROWTYPE;
        v_credential uuid:=pg_catalog.gen_random_uuid();
BEGIN
 IF p_token_digest IS NULL OR p_token_digest!~'^[0-9a-f]{64}$'
    OR p_account IS NULL OR p_email IS NULL OR p_password_hash IS NULL
    OR p_password_hash NOT LIKE '$argon2id$%'
    OR p_credential_id_digest IS NULL OR p_credential_id_digest!~'^[0-9a-f]{64}$'
    OR p_public_key_cose IS NULL OR octet_length(p_public_key_cose)>4096
    OR p_attestation_digest IS NULL OR p_attestation_digest!~'^[0-9a-f]{64}$'
    OR p_attestation_format IS NULL OR p_attestation_format='none'
    OR p_correlation IS NULL THEN RETURN false; END IF;
 SELECT * INTO v_authorization FROM platform.platform_bootstrap_authorizations
 WHERE token_digest=p_token_digest AND status='PENDING' FOR UPDATE;
 IF NOT FOUND OR clock_timestamp()>=v_authorization.expires_at THEN RETURN false; END IF;
 IF EXISTS(SELECT 1 FROM platform.platform_account_roles WHERE role_code='PLATFORM_SUPER_ADMIN' AND active)
 THEN RETURN false; END IF;
 INSERT INTO platform.accounts(id,normalized_email,password_hash,status,email_verified,email_verified_at,
    mfa_required,privileged)
 VALUES(p_account,lower(btrim(p_email)),p_password_hash,'ACTIVE',true,clock_timestamp(),true,true)
 ON CONFLICT(normalized_email) DO UPDATE SET password_hash=EXCLUDED.password_hash
 RETURNING id INTO p_account;
 INSERT INTO platform.platform_account_roles(account_id,role_code,active,grant_version,granted_by)
 VALUES(p_account,'PLATFORM_SUPER_ADMIN',true,1,p_account)
 ON CONFLICT(account_id,role_code) DO UPDATE SET active=true,grant_version=platform_account_roles.grant_version+1;
 INSERT INTO platform.platform_admin_credentials(
   id,account_id,credential_id_digest,public_key_cose,attestation_evidence_digest,
   attestation_format,uv_verified,backup_eligible,backup_state,hardware_assured,aaguid,status)
 VALUES(v_credential,p_account,p_credential_id_digest,p_public_key_cose,p_attestation_digest,
   p_attestation_format,true,false,false,true,p_aaguid,'ACTIVE');
 UPDATE platform.platform_bootstrap_authorizations
 SET status='CONSUMED',consumed_at=clock_timestamp(),account_id=p_account
 WHERE id=v_authorization.id;
 PERFORM platform.record_security_audit(p_account,NULL,'ROLE_CHANGED','ACCOUNT',
   p_account::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

CREATE FUNCTION platform.create_platform_administrator_session(
 p_session uuid,p_account uuid,p_binding_digest text,p_hostname text,p_credential_digest text,
 p_attestation_digest text,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_account platform.accounts%ROWTYPE; v_credential platform.platform_admin_credentials%ROWTYPE;
BEGIN
 IF p_session IS NULL OR p_account IS NULL OR p_binding_digest IS NULL
    OR p_hostname<>'admin.hich.com' OR p_credential_digest IS NULL
    OR p_attestation_digest IS NULL OR p_correlation IS NULL THEN RETURN false; END IF;
 SELECT * INTO v_account FROM platform.accounts WHERE id=p_account FOR UPDATE;
 IF NOT FOUND OR v_account.status<>'ACTIVE' OR NOT v_account.email_verified
    OR NOT v_account.privileged OR NOT v_account.mfa_required THEN RETURN false; END IF;
 SELECT * INTO v_credential FROM platform.platform_admin_credentials
 WHERE account_id=p_account AND credential_id_digest=p_credential_digest
   AND attestation_evidence_digest=p_attestation_digest
   AND status='ACTIVE' AND uv_verified AND hardware_assured
 FOR UPDATE;
 IF NOT FOUND THEN RETURN false; END IF;
 IF NOT EXISTS(SELECT 1 FROM platform.platform_account_roles WHERE account_id=p_account AND active)
 THEN RETURN false; END IF;
 INSERT INTO platform.platform_administrator_sessions(
   id,account_id,session_binding_digest,hostname,account_version,hardware_assurance,
   credential_id_digest,attestation_evidence_digest,attestation_verified_at,
   created_at,last_access_at,expires_at)
 VALUES(p_session,p_account,p_binding_digest,p_hostname,v_account.security_version,'HARDWARE_ATTESTED',
   p_credential_digest,p_attestation_digest,clock_timestamp(),
   clock_timestamp(),clock_timestamp(),clock_timestamp()+INTERVAL '8 hours');
 UPDATE platform.platform_admin_credentials SET last_used_at=clock_timestamp(),
   signature_count=signature_count+1 WHERE id=v_credential.id;
 PERFORM platform.record_security_audit(p_account,NULL,'LOGIN_SUCCEEDED','SESSION',
   p_session::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

CREATE FUNCTION platform.begin_platform_step_up(
 p_id uuid,p_session uuid,p_account uuid,p_binding_digest text,p_hostname text,
 p_permission text,p_target_type text,p_target_id text,p_details_digest text,p_options text,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_account,p_binding_digest,p_hostname,p_permission)
    OR p_id IS NULL OR p_target_id IS NULL OR p_details_digest IS NULL
    OR p_options IS NULL OR octet_length(p_options)>65536 OR p_correlation IS NULL
 THEN RETURN false; END IF;
 INSERT INTO platform.platform_step_up_authorizations(
   id,platform_session_id,account_id,permission_code,target_type,target_id,
   details_digest,challenge_options,expires_at)
 VALUES(p_id,p_session,p_account,p_permission,p_target_type,p_target_id,
   p_details_digest,p_options,clock_timestamp()+INTERVAL '5 minutes');
 PERFORM platform.record_security_audit(p_account,NULL,'STEP_UP_CREATED','STEP_UP',
   p_id::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

CREATE FUNCTION platform.verify_platform_step_up(
 p_id uuid,p_session uuid,p_account uuid,p_binding_digest text,p_hostname text,p_verified boolean)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF NOT p_verified OR NOT platform.authorize_platform_session(
   p_session,p_account,p_binding_digest,p_hostname,
   (SELECT permission_code FROM platform.platform_step_up_authorizations WHERE id=p_id))
 THEN RETURN false; END IF;
 UPDATE platform.platform_step_up_authorizations
 SET verified_at=clock_timestamp()
 WHERE id=p_id AND platform_session_id=p_session AND account_id=p_account
   AND verified_at IS NULL AND consumed_at IS NULL AND clock_timestamp()<expires_at;
 IF NOT FOUND THEN RETURN false; END IF;
 PERFORM platform.record_security_audit(p_account,NULL,'STEP_UP_SUCCEEDED','STEP_UP',
   p_id::text,'SUCCEEDED',pg_catalog.gen_random_uuid());
 RETURN true;
END;
$$;

CREATE FUNCTION platform.change_registration_policy(
 p_session uuid,p_actor uuid,p_binding text,p_hostname text,p_expected_version bigint,
 p_manual_approval_required boolean,p_step_up uuid,p_correlation uuid,p_idempotency_digest text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_policy platform.registration_policy%ROWTYPE;
        v_new_version bigint;
        v_step platform.platform_step_up_authorizations%ROWTYPE;
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_actor,p_binding,p_hostname,
   'platform.registration.policy.manage')
    OR p_expected_version IS NULL OR p_expected_version<1
    OR p_manual_approval_required IS NULL OR p_step_up IS NULL
    OR p_correlation IS NULL OR p_idempotency_digest IS NULL
 THEN RETURN false; END IF;
 SELECT * INTO v_step FROM platform.platform_step_up_authorizations
 WHERE id=p_step_up AND platform_session_id=p_session AND account_id=p_actor
   AND permission_code='platform.registration.policy.manage'
   AND target_type='RESOURCE' AND target_id='REGISTRATION_POLICY'
   AND verified_at IS NOT NULL AND consumed_at IS NULL
   AND clock_timestamp()<expires_at FOR UPDATE;
 IF NOT FOUND THEN RETURN false; END IF;
 SELECT * INTO v_policy FROM platform.registration_policy WHERE singleton FOR UPDATE;
 IF NOT FOUND OR v_policy.version<>p_expected_version THEN RETURN false; END IF;
 IF v_policy.manual_approval_required=p_manual_approval_required THEN
   UPDATE platform.platform_step_up_authorizations SET consumed_at=clock_timestamp() WHERE id=p_step_up;
   RETURN true;
 END IF;
 INSERT INTO platform.registration_policy_history(
   version,manual_approval_required,actor_id,changed_at,correlation_id,
   change_kind,previous_manual_approval_required,idempotency_digest)
 VALUES(v_policy.version+1,p_manual_approval_required,p_actor,clock_timestamp(),p_correlation,
   'CHANGE',v_policy.manual_approval_required,p_idempotency_digest)
 ON CONFLICT(version) DO NOTHING
 RETURNING version INTO v_new_version;
 IF v_new_version IS NULL THEN
   SELECT version INTO v_new_version FROM platform.registration_policy_history
   WHERE actor_id=p_actor AND idempotency_digest=p_idempotency_digest;
   IF v_new_version IS NULL THEN RETURN false; END IF;
 END IF;
 UPDATE platform.registration_policy
 SET manual_approval_required=p_manual_approval_required,version=v_new_version,
   updated_at=clock_timestamp(),updated_by=p_actor WHERE singleton;
 UPDATE platform.platform_step_up_authorizations SET consumed_at=clock_timestamp() WHERE id=p_step_up;
 PERFORM platform.record_security_audit(p_actor,NULL,'REGISTRATION_POLICY_CHANGED','PERMISSION',
   'REGISTRATION_POLICY','SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

CREATE FUNCTION platform.create_administrator_invitation(
 p_session uuid,p_actor uuid,p_binding text,p_hostname text,p_target_email text,
 p_role text,p_token_digest text,p_idempotency_digest text,p_expires_at timestamptz,p_correlation uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_id uuid:=pg_catalog.gen_random_uuid(); v_existing platform.platform_admin_invitations%ROWTYPE;
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_actor,p_binding,p_hostname,'platform.admins.invite')
    OR p_target_email IS NULL OR p_target_email<>lower(btrim(p_target_email))
    OR p_role NOT IN ('PLATFORM_ADMIN','PLATFORM_SUPPORT_OFFICER','PLATFORM_BILLING_OFFICER','PLATFORM_TECHNICAL_OPERATOR','PLATFORM_AUDITOR')
    OR p_token_digest IS NULL OR p_token_digest!~'^[0-9a-f]{64}$'
    OR p_idempotency_digest IS NULL OR p_idempotency_digest!~'^[0-9a-f]{64}$'
    OR p_expires_at IS NULL OR p_expires_at<=clock_timestamp() OR p_expires_at>clock_timestamp()+INTERVAL '24 hours'
 THEN RETURN NULL; END IF;
 SELECT * INTO v_existing FROM platform.platform_admin_invitations
 WHERE inviter_account_id=p_actor AND idempotency_digest=p_idempotency_digest FOR UPDATE;
 IF FOUND THEN RETURN v_existing.id; END IF;
 INSERT INTO platform.platform_admin_invitations(
  id,target_email,role_code,inviter_account_id,token_digest,idempotency_digest,expires_at)
 VALUES(v_id,p_target_email,p_role,p_actor,p_token_digest,p_idempotency_digest,p_expires_at);
 PERFORM platform.record_security_audit(p_actor,NULL,'ROLE_CHANGED','ACCOUNT',
   v_id::text,'SUCCEEDED',p_correlation);
 RETURN v_id;
END;
$$;

CREATE FUNCTION platform.accept_administrator_invitation(
 p_invitation uuid,p_token_digest text,p_account uuid,p_password_hash text,
 p_credential_id_digest text,p_public_key_cose bytea,p_attestation_digest text,
 p_attestation_format text,p_aaguid uuid,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_invitation platform.platform_admin_invitations%ROWTYPE;
        v_credential uuid:=pg_catalog.gen_random_uuid();
BEGIN
 SELECT * INTO v_invitation FROM platform.platform_admin_invitations
 WHERE id=p_invitation AND token_digest=p_token_digest AND status='PENDING' FOR UPDATE;
 IF NOT FOUND OR clock_timestamp()>=v_invitation.expires_at THEN RETURN false; END IF;
 IF p_account IS NULL OR p_password_hash IS NULL OR p_password_hash NOT LIKE '$argon2id$%'
    OR p_credential_id_digest IS NULL OR p_credential_id_digest!~'^[0-9a-f]{64}$'
    OR p_public_key_cose IS NULL OR octet_length(p_public_key_cose)>4096
    OR p_attestation_digest IS NULL OR p_attestation_digest!~'^[0-9a-f]{64}$'
    OR p_attestation_format IS NULL OR p_attestation_format='none'
    OR p_correlation IS NULL THEN RETURN false; END IF;
 INSERT INTO platform.accounts(id,normalized_email,password_hash,status,email_verified,email_verified_at,
    mfa_required,privileged)
 VALUES(p_account,v_invitation.target_email,p_password_hash,'ACTIVE',true,clock_timestamp(),true,true)
 ON CONFLICT(id) DO UPDATE SET password_hash=EXCLUDED.password_hash,
    status='ACTIVE',email_verified=true,email_verified_at=COALESCE(platform.accounts.email_verified_at,clock_timestamp()),
    mfa_required=true,privileged=true;
 INSERT INTO platform.platform_account_roles(account_id,role_code,active,grant_version,granted_by)
 SELECT p_account,v_invitation.role_code,true,1,v_invitation.inviter_account_id
 ON CONFLICT(account_id,role_code) DO UPDATE SET active=true,grant_version=platform_account_roles.grant_version+1;
 INSERT INTO platform.platform_admin_credentials(
   id,account_id,credential_id_digest,public_key_cose,attestation_evidence_digest,
   attestation_format,uv_verified,backup_eligible,backup_state,hardware_assured,aaguid,status)
 VALUES(v_credential,p_account,p_credential_id_digest,p_public_key_cose,p_attestation_digest,
   p_attestation_format,true,false,false,true,p_aaguid,'ACTIVE');
 UPDATE platform.platform_admin_invitations SET status='ACCEPTED',account_id=p_account,consumed_at=clock_timestamp()
 WHERE id=p_invitation;
 PERFORM platform.record_security_audit(p_account,NULL,'ROLE_CHANGED','ACCOUNT',
   p_account::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

CREATE FUNCTION platform.revoke_administrator(
 p_session uuid,p_actor uuid,p_binding text,p_hostname text,p_target uuid,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_target_role platform.platform_account_roles%ROWTYPE;
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_actor,p_binding,p_hostname,'platform.admins.roles.manage')
    OR p_target IS NULL OR p_target=p_actor OR p_correlation IS NULL THEN RETURN false; END IF;
 IF NOT EXISTS(SELECT 1 FROM platform.platform_account_roles
   WHERE account_id=p_target AND role_code='PLATFORM_SUPER_ADMIN' AND active)
 AND NOT EXISTS(SELECT 1 FROM platform.platform_account_roles
   WHERE account_id=p_target AND active)
 THEN RETURN false; END IF;
 IF EXISTS(SELECT 1 FROM platform.platform_account_roles
   WHERE account_id=p_target AND role_code='PLATFORM_SUPER_ADMIN' AND active)
 AND (SELECT count(*) FROM platform.platform_account_roles WHERE role_code='PLATFORM_SUPER_ADMIN' AND active)<=1
 THEN RETURN false; END IF;
 UPDATE platform.platform_account_roles SET active=false,grant_version=grant_version+1
 WHERE account_id=p_target;
 UPDATE platform.platform_administrator_sessions SET revoked_at=COALESCE(revoked_at,clock_timestamp())
 WHERE account_id=p_target;
 PERFORM platform.record_security_audit(p_actor,NULL,'ROLE_CHANGED','ACCOUNT',
   p_target::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

CREATE FUNCTION platform.revoke_administrator_sessions(
 p_session uuid,p_actor uuid,p_binding text,p_hostname text,p_target uuid,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_actor,p_binding,p_hostname,'platform.admins.sessions.revoke')
    OR p_target IS NULL OR p_correlation IS NULL THEN RETURN false; END IF;
 UPDATE platform.platform_administrator_sessions SET revoked_at=COALESCE(revoked_at,clock_timestamp())
 WHERE account_id=p_target;
 PERFORM platform.record_security_audit(p_actor,NULL,'SESSIONS_REVOKED','SESSION',
   p_target::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

CREATE FUNCTION platform.change_support_ticket_status(
 p_session uuid,p_account uuid,p_binding text,p_hostname text,p_ticket uuid,
 p_expected_version bigint,p_status text,p_step_up uuid,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_current varchar(24); v_step platform.platform_step_up_authorizations%ROWTYPE;
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_account,p_binding,p_hostname,'platform.support.manage')
    OR p_status NOT IN ('OPEN','IN_PROGRESS','WAITING_FOR_CUSTOMER','RESOLVED','CLOSED')
    OR p_step_up IS NULL OR p_correlation IS NULL THEN RETURN false; END IF;
 SELECT status INTO v_current FROM platform.support_tickets WHERE id=p_ticket AND version=p_expected_version;
 IF NOT FOUND THEN RETURN false; END IF;
 IF EXISTS(SELECT 1 FROM platform.platform_account_roles par
   WHERE par.account_id=p_account AND par.active AND par.role_code='PLATFORM_SUPPORT_OFFICER'
   AND NOT EXISTS(SELECT 1 FROM platform.platform_account_roles privileged
     WHERE privileged.account_id=p_account AND privileged.active
       AND privileged.role_code IN ('PLATFORM_SUPER_ADMIN','PLATFORM_ADMIN')))
    AND NOT EXISTS(SELECT 1 FROM platform.support_tickets WHERE id=p_ticket AND assigned_admin_id=p_account)
 THEN RETURN false; END IF;
 IF NOT ((v_current IN ('OPEN','IN_PROGRESS','WAITING_FOR_CUSTOMER','RESOLVED') AND p_status IN ('IN_PROGRESS','WAITING_FOR_CUSTOMER','RESOLVED','CLOSED'))
       OR v_current='IN_PROGRESS' AND p_status='OPEN') THEN RETURN false; END IF;
 SELECT * INTO v_step FROM platform.platform_step_up_authorizations
 WHERE id=p_step_up AND platform_session_id=p_session AND account_id=p_account
   AND permission_code='platform.support.manage' AND target_type='SUPPORT_TICKET'
   AND target_id=p_ticket::text AND verified_at IS NOT NULL AND consumed_at IS NULL
   AND clock_timestamp()<expires_at FOR UPDATE;
 IF NOT FOUND THEN RETURN false; END IF;
 UPDATE platform.support_tickets SET status=p_status,version=version+1,updated_at=clock_timestamp()
 WHERE id=p_ticket AND version=p_expected_version;
 IF NOT FOUND THEN RETURN false; END IF;
 UPDATE platform.platform_step_up_authorizations SET consumed_at=clock_timestamp() WHERE id=p_step_up;
 PERFORM platform.record_security_audit(p_account,NULL,'SUPPORT_TICKET_STATUS_CHANGED','SUPPORT_TICKET',
   p_ticket::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

REVOKE ALL ON TABLE platform.platform_bootstrap_authorizations,platform.platform_admin_invitations,
 platform.platform_admin_credentials,platform.platform_step_up_authorizations,platform.platform_dual_approvals
 FROM PUBLIC,hich_runtime;
REVOKE ALL ON FUNCTION platform.initiate_first_administrator_bootstrap(uuid,text,timestamptz,uuid),
 platform.complete_first_administrator_bootstrap(text,uuid,text,text,text,bytea,text,text,uuid,uuid),
 platform.create_platform_administrator_session(uuid,uuid,text,text,text,text,uuid),
 platform.begin_platform_step_up(uuid,uuid,uuid,text,text,text,text,text,text,text,uuid),
 platform.verify_platform_step_up(uuid,uuid,uuid,text,text,boolean),
 platform.change_registration_policy(uuid,uuid,text,text,bigint,boolean,uuid,uuid,text),
 platform.create_administrator_invitation(uuid,uuid,text,text,text,text,text,text,timestamptz,uuid)
 FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.initiate_first_administrator_bootstrap(uuid,text,timestamptz,uuid),
 platform.complete_first_administrator_bootstrap(text,uuid,text,text,text,bytea,text,text,uuid,uuid),
 platform.create_platform_administrator_session(uuid,uuid,text,text,text,text,uuid),
 platform.begin_platform_step_up(uuid,uuid,uuid,text,text,text,text,text,text,text,uuid),
 platform.verify_platform_step_up(uuid,uuid,uuid,text,text,boolean),
 platform.change_registration_policy(uuid,uuid,text,text,bigint,boolean,uuid,uuid,text),
 platform.create_administrator_invitation(uuid,uuid,text,text,text,text,text,text,timestamptz,uuid)
 TO hich_runtime;

REVOKE ALL ON FUNCTION platform.accept_administrator_invitation(uuid,text,uuid,text,text,bytea,text,text,uuid,uuid),
 platform.revoke_administrator(uuid,uuid,text,text,uuid,uuid),
 platform.revoke_administrator_sessions(uuid,uuid,text,text,uuid,uuid),
 platform.change_support_ticket_status(uuid,uuid,text,text,uuid,bigint,text,uuid,uuid)
 FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.accept_administrator_invitation(uuid,text,uuid,text,text,bytea,text,text,uuid,uuid),
 platform.revoke_administrator(uuid,uuid,text,text,uuid,uuid),
 platform.revoke_administrator_sessions(uuid,uuid,text,text,uuid,uuid),
 platform.change_support_ticket_status(uuid,uuid,text,text,uuid,bigint,text,uuid,uuid)
 TO hich_runtime;
