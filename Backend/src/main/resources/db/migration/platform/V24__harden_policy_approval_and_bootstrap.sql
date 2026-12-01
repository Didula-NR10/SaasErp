CREATE OR REPLACE FUNCTION platform.request_registration_policy_change(
 p_id uuid,p_session uuid,p_actor uuid,p_binding text,p_hostname text,
 p_expected_version bigint,p_requested boolean,p_requester_step_up uuid,
 p_idempotency_digest text,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_policy platform.registration_policy%ROWTYPE;
        v_existing platform.platform_dual_approvals%ROWTYPE;
        v_details text; v_digest text;
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_actor,p_binding,p_hostname,
      'platform.registration.policy.manage')
    OR p_id IS NULL OR p_expected_version IS NULL OR p_requested IS NULL
    OR p_requester_step_up IS NULL OR p_idempotency_digest IS NULL OR p_correlation IS NULL
 THEN RETURN false; END IF;
 SELECT * INTO v_policy FROM platform.registration_policy WHERE singleton FOR SHARE;
 IF NOT FOUND OR v_policy.version<>p_expected_version THEN RETURN false; END IF;
 v_details:='expectedVersion='||p_expected_version||'&old='||v_policy.manual_approval_required||
   '&requested='||p_requested;
 v_digest:=encode(sha256(convert_to(v_details,'UTF8')),'hex');
 PERFORM 1 FROM platform.platform_step_up_authorizations
 WHERE id=p_requester_step_up AND platform_session_id=p_session AND account_id=p_actor
   AND permission_code='platform.registration.policy.manage'
   AND target_type='RESOURCE' AND target_id='REGISTRATION_POLICY'
   AND details_digest=v_digest AND verified_at IS NOT NULL AND consumed_at IS NULL
   AND clock_timestamp()<expires_at FOR UPDATE;
 IF NOT FOUND THEN RETURN false; END IF;
 SELECT * INTO v_existing FROM platform.platform_dual_approvals
 WHERE requester_id=p_actor AND idempotency_digest=p_idempotency_digest FOR UPDATE;
 IF FOUND THEN
   RETURN v_existing.permission_code='platform.registration.policy.manage'
     AND v_existing.target_type='RESOURCE'
     AND v_existing.target_id='REGISTRATION_POLICY'
     AND v_existing.details_digest=v_digest;
 END IF;
 UPDATE platform.platform_step_up_authorizations SET consumed_at=clock_timestamp()
 WHERE id=p_requester_step_up;
 INSERT INTO platform.platform_dual_approvals(
   id,permission_code,target_type,target_id,details_digest,requester_id,requester_session_id,
   requester_step_up_id,idempotency_digest,status,expires_at)
 VALUES(p_id,'platform.registration.policy.manage','RESOURCE','REGISTRATION_POLICY',v_digest,
   p_actor,p_session,p_requester_step_up,p_idempotency_digest,'REQUESTED',
   clock_timestamp()+INTERVAL '15 minutes');
 PERFORM platform.record_security_audit(p_actor,NULL,'DUAL_APPROVAL_REQUESTED','APPROVAL',
   p_id::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

CREATE OR REPLACE FUNCTION platform.change_registration_policy(
 p_session uuid,p_actor uuid,p_binding text,p_hostname text,p_expected_version bigint,
 p_manual_approval_required boolean,p_step_up uuid,p_approval uuid,p_correlation uuid,
 p_idempotency_digest text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_policy platform.registration_policy%ROWTYPE;
        v_approval platform.platform_dual_approvals%ROWTYPE;
        v_details text; v_digest text; v_new_version bigint;
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_actor,p_binding,p_hostname,
      'platform.registration.policy.manage')
    OR p_expected_version IS NULL OR p_manual_approval_required IS NULL
    OR p_step_up IS NULL OR p_approval IS NULL OR p_correlation IS NULL
 THEN RETURN false; END IF;
 SELECT * INTO v_policy FROM platform.registration_policy WHERE singleton FOR UPDATE;
 IF NOT FOUND OR v_policy.version<>p_expected_version THEN RETURN false; END IF;
 SELECT * INTO v_approval FROM platform.platform_dual_approvals WHERE id=p_approval FOR UPDATE;
 IF NOT FOUND OR v_approval.status<>'APPROVED'
    OR v_approval.requester_id<>p_actor OR v_approval.approver_id IS NULL
    OR v_approval.approver_id=p_actor OR v_approval.requester_session_id<>p_session
    OR clock_timestamp()>=v_approval.expires_at THEN RETURN false; END IF;
 v_details:='expectedVersion='||p_expected_version||'&old='||v_policy.manual_approval_required||
   '&requested='||p_manual_approval_required;
 v_digest:=encode(sha256(convert_to(v_details,'UTF8')),'hex');
 IF v_approval.details_digest<>v_digest
    OR v_approval.permission_code<>'platform.registration.policy.manage'
    OR v_approval.target_type<>'RESOURCE'
    OR v_approval.target_id<>'REGISTRATION_POLICY'
 THEN RETURN false; END IF;
 PERFORM 1 FROM platform.platform_step_up_authorizations
 WHERE id=p_step_up AND platform_session_id=p_session AND account_id=p_actor
   AND permission_code='platform.registration.policy.manage'
   AND target_type='RESOURCE' AND target_id='REGISTRATION_POLICY'
   AND details_digest=v_digest AND verified_at IS NOT NULL AND consumed_at IS NULL
   AND clock_timestamp()<expires_at FOR UPDATE;
 IF NOT FOUND THEN RETURN false; END IF;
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
 UPDATE platform.registration_policy SET manual_approval_required=p_manual_approval_required,
   version=v_new_version,updated_at=clock_timestamp(),updated_by=p_actor WHERE singleton;
 UPDATE platform.platform_step_up_authorizations SET consumed_at=clock_timestamp()
 WHERE id=p_step_up;
 UPDATE platform.platform_dual_approvals SET status='CONSUMED',consumed_at=clock_timestamp()
 WHERE id=p_approval;
 PERFORM platform.record_security_audit(p_actor,NULL,'REGISTRATION_POLICY_CHANGED','PERMISSION',
   'REGISTRATION_POLICY','SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

CREATE OR REPLACE FUNCTION platform.complete_first_administrator_bootstrap(
 p_token_digest text,p_account uuid,p_email text,p_password_hash text,
 p_credential_id_digest text,p_credential_id bytea,p_public_key_cose bytea,
 p_attestation_digest text,p_attestation_format text,p_aaguid uuid,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_authorization platform.platform_bootstrap_authorizations%ROWTYPE;
        v_credential uuid:=pg_catalog.gen_random_uuid();
BEGIN
 IF p_token_digest IS NULL OR p_token_digest!~'^[0-9a-f]{64}$'
    OR p_account IS NULL OR p_email IS NULL OR p_password_hash IS NULL
    OR p_password_hash NOT LIKE '$argon2id$%' OR p_credential_id IS NULL
    OR octet_length(p_credential_id) NOT BETWEEN 16 AND 1023
    OR p_credential_id_digest IS NULL OR p_credential_id_digest!~'^[0-9a-f]{64}$'
    OR p_public_key_cose IS NULL OR octet_length(p_public_key_cose)>4096
    OR p_attestation_digest IS NULL OR p_attestation_digest!~'^[0-9a-f]{64}$'
    OR p_attestation_format IS NULL OR p_attestation_format='none'
    OR p_correlation IS NULL THEN RETURN false; END IF;
 SELECT * INTO v_authorization FROM platform.platform_bootstrap_authorizations
 WHERE token_digest=p_token_digest AND status='PENDING' FOR UPDATE;
 IF NOT FOUND OR clock_timestamp()>=v_authorization.expires_at THEN RETURN false; END IF;
 IF EXISTS(SELECT 1 FROM platform.platform_account_roles WHERE role_code='PLATFORM_SUPER_ADMIN' AND active)
 OR EXISTS(SELECT 1 FROM platform.accounts WHERE id=p_account OR normalized_email=lower(btrim(p_email)))
 THEN RETURN false; END IF;
 INSERT INTO platform.accounts(id,normalized_email,password_hash,status,email_verified,email_verified_at,
    mfa_required,privileged)
 VALUES(p_account,lower(btrim(p_email)),p_password_hash,'ACTIVE',true,clock_timestamp(),true,true);
 INSERT INTO platform.platform_account_roles(account_id,role_code,active,grant_version,granted_by)
 VALUES(p_account,'PLATFORM_SUPER_ADMIN',true,1,p_account);
 INSERT INTO platform.platform_admin_credentials(
   id,account_id,credential_id,credential_id_digest,public_key_cose,attestation_evidence_digest,
   attestation_format,uv_verified,backup_eligible,backup_state,hardware_assured,aaguid,status)
 VALUES(v_credential,p_account,p_credential_id,p_credential_id_digest,p_public_key_cose,p_attestation_digest,
   p_attestation_format,true,false,false,true,p_aaguid,'ACTIVE');
 UPDATE platform.platform_bootstrap_authorizations
 SET status='CONSUMED',consumed_at=clock_timestamp(),account_id=p_account
 WHERE id=v_authorization.id;
 PERFORM platform.record_security_audit(p_account,NULL,'ROLE_CHANGED','ACCOUNT',
   p_account::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

REVOKE ALL ON FUNCTION platform.request_registration_policy_change(uuid,uuid,uuid,text,text,bigint,boolean,uuid,text,uuid),
 platform.change_registration_policy(uuid,uuid,text,text,bigint,boolean,uuid,uuid,uuid,text),
 platform.complete_first_administrator_bootstrap(text,uuid,text,text,text,bytea,bytea,text,text,uuid,uuid)
 FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.request_registration_policy_change(uuid,uuid,uuid,text,text,bigint,boolean,uuid,text,uuid),
 platform.change_registration_policy(uuid,uuid,text,text,bigint,boolean,uuid,uuid,uuid,text),
 platform.complete_first_administrator_bootstrap(text,uuid,text,text,text,bytea,bytea,text,text,uuid,uuid)
 TO hich_runtime;
