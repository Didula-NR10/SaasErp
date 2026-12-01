DROP FUNCTION platform.change_registration_policy(uuid,uuid,text,text,bigint,boolean,uuid,uuid,text);

CREATE FUNCTION platform.request_registration_policy_change(
 p_id uuid,p_session uuid,p_actor uuid,p_binding text,p_hostname text,
 p_expected_version bigint,p_requested boolean,p_requester_step_up uuid,
 p_idempotency_digest text,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_policy platform.registration_policy%ROWTYPE;
        v_details text; v_digest text;
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_actor,p_binding,p_hostname,
      'platform.registration.policy.manage')
    OR p_id IS NULL OR p_expected_version IS NULL OR p_requested IS NULL
    OR p_requester_step_up IS NULL OR p_idempotency_digest IS NULL OR p_correlation IS NULL
 THEN RETURN false; END IF;
 SELECT * INTO v_policy FROM platform.registration_policy WHERE singleton FOR SHARE;
 IF NOT FOUND OR v_policy.version<>p_expected_version THEN RETURN false; END IF;
 PERFORM 1 FROM platform.platform_step_up_authorizations
 WHERE id=p_requester_step_up AND platform_session_id=p_session AND account_id=p_actor
   AND permission_code='platform.registration.policy.manage'
   AND target_type='RESOURCE' AND target_id='REGISTRATION_POLICY'
   AND verified_at IS NOT NULL AND consumed_at IS NULL
   AND clock_timestamp()<expires_at FOR UPDATE;
 IF NOT FOUND THEN RETURN false; END IF;
 v_details:='expectedVersion='||p_expected_version||'&old='||v_policy.manual_approval_required||
   '&requested='||p_requested;
 v_digest:=encode(sha256(convert_to(v_details,'UTF8')),'hex');
 UPDATE platform.platform_step_up_authorizations SET consumed_at=clock_timestamp()
 WHERE id=p_requester_step_up;
 INSERT INTO platform.platform_dual_approvals(
   id,permission_code,target_type,target_id,details_digest,requester_id,requester_session_id,
   requester_step_up_id,idempotency_digest,status,expires_at)
 VALUES(p_id,'platform.registration.policy.manage','RESOURCE','REGISTRATION_POLICY',v_digest,
   p_actor,p_session,p_requester_step_up,p_idempotency_digest,'REQUESTED',
   clock_timestamp()+INTERVAL '15 minutes')
 ON CONFLICT(requester_id,idempotency_digest) DO NOTHING;
 PERFORM platform.record_security_audit(p_actor,NULL,'DUAL_APPROVAL_REQUESTED','APPROVAL',
   p_id::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

CREATE FUNCTION platform.approve_registration_policy_change(
 p_approval uuid,p_session uuid,p_actor uuid,p_binding text,p_hostname text,
 p_approver_step_up uuid,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_approval platform.platform_dual_approvals%ROWTYPE;
BEGIN
 IF NOT platform.authorize_platform_session(p_session,p_actor,p_binding,p_hostname,
      'platform.registration.policy.manage') OR p_approval IS NULL
    OR p_actor IS NULL OR p_approver_step_up IS NULL OR p_correlation IS NULL
 THEN RETURN false; END IF;
 SELECT * INTO v_approval FROM platform.platform_dual_approvals WHERE id=p_approval FOR UPDATE;
 IF NOT FOUND OR v_approval.status<>'REQUESTED'
    OR v_approval.requester_id=p_actor OR clock_timestamp()>=v_approval.expires_at
 THEN RETURN false; END IF;
 PERFORM 1 FROM platform.platform_step_up_authorizations
 WHERE id=p_approver_step_up AND platform_session_id=p_session AND account_id=p_actor
   AND permission_code=v_approval.permission_code
   AND target_type=v_approval.target_type AND target_id=v_approval.target_id
   AND verified_at IS NOT NULL AND consumed_at IS NULL
   AND clock_timestamp()<expires_at FOR UPDATE;
 IF NOT FOUND THEN RETURN false; END IF;
 UPDATE platform.platform_step_up_authorizations SET consumed_at=clock_timestamp()
 WHERE id=p_approver_step_up;
 UPDATE platform.platform_dual_approvals SET status='APPROVED',approver_id=p_actor,
   approver_session_id=p_session,approver_step_up_id=p_approver_step_up,
   approved_at=clock_timestamp() WHERE id=p_approval;
 PERFORM platform.record_security_audit(p_actor,NULL,'DUAL_APPROVAL_GRANTED','APPROVAL',
   p_approval::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

CREATE FUNCTION platform.change_registration_policy(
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
 INSERT INTO platform.registration_policy_history(
   version,manual_approval_required,actor_id,changed_at,correlation_id,
   change_kind,previous_manual_approval_required,idempotency_digest)
 VALUES(v_policy.version+1,p_manual_approval_required,p_actor,clock_timestamp(),p_correlation,
   'CHANGE',v_policy.manual_approval_required,p_idempotency_digest)
 RETURNING version INTO v_new_version;
 UPDATE platform.registration_policy SET manual_approval_required=p_manual_approval_required,
   version=v_new_version,updated_at=clock_timestamp(),updated_by=p_actor WHERE singleton;
 UPDATE platform.platform_dual_approvals SET status='CONSUMED',consumed_at=clock_timestamp()
 WHERE id=p_approval;
 UPDATE platform.platform_step_up_authorizations SET consumed_at=clock_timestamp()
 WHERE id=p_step_up;
 PERFORM platform.record_security_audit(p_actor,NULL,'REGISTRATION_POLICY_CHANGED','PERMISSION',
   'REGISTRATION_POLICY','SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

REVOKE ALL ON FUNCTION platform.request_registration_policy_change(uuid,uuid,uuid,text,text,bigint,boolean,uuid,text,uuid),
 platform.approve_registration_policy_change(uuid,uuid,uuid,text,text,uuid,uuid),
 platform.change_registration_policy(uuid,uuid,text,text,bigint,boolean,uuid,uuid,uuid,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.request_registration_policy_change(uuid,uuid,uuid,text,text,bigint,boolean,uuid,text,uuid),
 platform.approve_registration_policy_change(uuid,uuid,uuid,text,text,uuid,uuid),
 platform.change_registration_policy(uuid,uuid,text,text,bigint,boolean,uuid,uuid,uuid,text) TO hich_runtime;
