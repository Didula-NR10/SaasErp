-- Administrator cryptographic ceremonies. Existing migrations remain immutable.
CREATE FUNCTION platform.eligible_administrator_credentials(p_account uuid,p_lock boolean DEFAULT false)
RETURNS SETOF platform.platform_admin_credentials
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF p_lock THEN
  RETURN QUERY SELECT c.* FROM platform.platform_admin_credentials c
   WHERE c.account_id=p_account AND c.status='ACTIVE' AND c.uv_verified AND c.hardware_assured
    AND NOT c.backup_eligible AND NOT c.backup_state
   ORDER BY c.id FOR UPDATE;
 ELSE
  RETURN QUERY SELECT c.* FROM platform.platform_admin_credentials c
   WHERE c.account_id=p_account AND c.status='ACTIVE' AND c.uv_verified AND c.hardware_assured
    AND NOT c.backup_eligible AND NOT c.backup_state ORDER BY c.id;
 END IF;
END; $$;
CREATE FUNCTION platform.update_administrator_credential_state(
 p_account uuid,p_digest text,p_previous bigint,p_counter bigint,p_uv boolean)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF p_uv IS DISTINCT FROM true OR p_counter IS NULL OR p_counter<0
    OR (p_previous>0 AND p_counter<=p_previous) THEN RETURN false; END IF;
 UPDATE platform.platform_admin_credentials SET signature_count=p_counter,last_used_at=clock_timestamp()
 WHERE account_id=p_account AND credential_id_digest=p_digest AND status='ACTIVE'
   AND signature_count=p_previous AND uv_verified AND hardware_assured
   AND NOT backup_eligible AND NOT backup_state;
 RETURN FOUND;
END; $$;
CREATE OR REPLACE FUNCTION platform.create_platform_administrator_session(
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
 UPDATE platform.platform_admin_credentials SET last_used_at=clock_timestamp() WHERE id=v_credential.id;
 PERFORM platform.record_security_audit(p_account,NULL,'LOGIN_SUCCEEDED','SESSION',
   p_session::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;


CREATE TABLE platform.administrator_ceremonies (
 id uuid PRIMARY KEY,
 account_id uuid NOT NULL,
 purpose text NOT NULL CHECK(purpose IN ('BOOTSTRAP','INVITATION','STEP_UP')),
 binding_digest text NOT NULL CHECK(binding_digest ~ '^[0-9a-f]{64}$'),
 context_digest text NOT NULL CHECK(context_digest ~ '^[0-9a-f]{64}$'),
 reference_id uuid,
 options_json text NOT NULL CHECK(octet_length(options_json)<=65536),
 consumed_at timestamptz,
 completed_at timestamptz,
 expires_at timestamptz NOT NULL DEFAULT clock_timestamp()+INTERVAL '2 minutes'
);
CREATE FUNCTION platform.begin_administrator_ceremony(p_id uuid,p_account uuid,p_purpose text,
 p_binding text,p_context text,p_reference uuid,p_options text)
RETURNS void LANGUAGE sql SECURITY DEFINER SET search_path=pg_catalog AS $$
 INSERT INTO platform.administrator_ceremonies(id,account_id,purpose,binding_digest,context_digest,reference_id,options_json)
 VALUES(p_id,p_account,p_purpose,p_binding,p_context,p_reference,p_options);
$$;
CREATE FUNCTION platform.consume_administrator_ceremony(p_id uuid,p_purpose text,p_binding text,p_context text)
RETURNS SETOF platform.administrator_ceremonies LANGUAGE sql SECURITY DEFINER SET search_path=pg_catalog AS $$
 UPDATE platform.administrator_ceremonies SET consumed_at=clock_timestamp()
 WHERE id=p_id AND purpose=p_purpose AND binding_digest=p_binding AND context_digest=p_context
   AND consumed_at IS NULL AND clock_timestamp()<expires_at RETURNING *;
$$;
-- Previous boolean verification and raw enrollment/session functions are internal only.
REVOKE ALL ON FUNCTION platform.verify_platform_step_up(uuid,uuid,uuid,text,text,boolean),
 platform.complete_first_administrator_bootstrap(text,uuid,text,text,text,bytea,bytea,text,text,uuid,uuid),
 platform.accept_administrator_invitation(uuid,text,uuid,text,text,bytea,bytea,text,text,uuid,uuid),
 platform.create_platform_administrator_session(uuid,uuid,text,text,text,text,uuid),
 platform.initiate_first_administrator_bootstrap(uuid,text,timestamptz,uuid)
 FROM PUBLIC,hich_runtime;
CREATE FUNCTION platform.finish_administrator_step_up(p_ceremony uuid,p_session uuid,p_account uuid,p_binding text,p_hostname text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE c platform.administrator_ceremonies%ROWTYPE;
BEGIN
 SELECT * INTO c FROM platform.administrator_ceremonies WHERE id=p_ceremony AND purpose='STEP_UP'
  AND account_id=p_account AND consumed_at IS NOT NULL AND completed_at IS NULL
  AND expires_at>clock_timestamp() FOR UPDATE;
 IF NOT FOUND OR c.context_digest<>encode(sha256(convert_to(p_session::text||':'||p_binding,'UTF8')),'hex')
 THEN RETURN false; END IF;
 IF NOT platform.verify_platform_step_up(c.reference_id,p_session,p_account,p_binding,p_hostname,true)
 THEN RETURN false; END IF;
 UPDATE platform.administrator_ceremonies SET completed_at=clock_timestamp() WHERE id=p_ceremony;
 RETURN true;
END; $$;
CREATE FUNCTION platform.finish_administrator_login(p_challenge uuid,p_session uuid,p_account uuid,
 p_binding text,p_hostname text,p_credential text,p_attestation text,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 PERFORM 1 FROM platform.platform_admin_login_challenges
 WHERE id=p_challenge AND account_id=p_account AND consumed_at IS NOT NULL
 AND expires_at>clock_timestamp() AND options_json::jsonb->'allowCredentials' @>
 jsonb_build_array(jsonb_build_object('id',rtrim(translate(encode(
  (SELECT credential_id FROM platform.platform_admin_credentials WHERE account_id=p_account
   AND credential_id_digest=p_credential),'base64'),'+/','-_'),'='))) FOR UPDATE;
 IF NOT FOUND THEN RETURN false; END IF;
 IF EXISTS(SELECT 1 FROM platform.platform_administrator_sessions WHERE id=p_challenge) THEN RETURN false; END IF;
 -- Use the challenge UUID as the unique session UUID to prevent repeated finalization.
 IF p_session<>p_challenge THEN RETURN false; END IF;
 RETURN platform.create_platform_administrator_session(p_session,p_account,p_binding,p_hostname,
  p_credential,p_attestation,p_correlation);
END; $$;
CREATE FUNCTION platform.finish_administrator_enrollment(p_ceremony uuid,p_purpose text,p_context text,
 p_email text,p_password text,p_credential_digest text,p_credential bytea,p_key bytea,
 p_attestation text,p_format text,p_aaguid uuid,p_counter bigint,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE c platform.administrator_ceremonies%ROWTYPE; ok boolean;
BEGIN
 SELECT * INTO c FROM platform.administrator_ceremonies WHERE id=p_ceremony AND purpose=p_purpose
 AND context_digest=p_context AND consumed_at IS NOT NULL AND completed_at IS NULL
 AND expires_at>clock_timestamp() FOR UPDATE;
 IF NOT FOUND OR p_counter IS NULL OR p_counter<0 THEN RETURN false; END IF;
 IF p_purpose='BOOTSTRAP' THEN
  ok:=platform.complete_first_administrator_bootstrap(p_context,c.account_id,p_email,p_password,
    p_credential_digest,p_credential,p_key,p_attestation,p_format,p_aaguid,p_correlation);
 ELSIF p_purpose='INVITATION' THEN
  ok:=platform.accept_administrator_invitation(c.reference_id,p_context,c.account_id,p_password,
    p_credential_digest,p_credential,p_key,p_attestation,p_format,p_aaguid,p_correlation);
 END IF;
 IF ok IS DISTINCT FROM true THEN RETURN false; END IF;
 UPDATE platform.platform_admin_credentials SET signature_count=p_counter WHERE credential_id_digest=p_credential_digest
 AND account_id=c.account_id;
 UPDATE platform.administrator_ceremonies SET completed_at=clock_timestamp() WHERE id=p_ceremony;
 RETURN true;
END; $$;
REVOKE ALL ON TABLE platform.administrator_ceremonies FROM PUBLIC,hich_runtime;
REVOKE ALL ON FUNCTION platform.eligible_administrator_credentials(uuid,boolean) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.eligible_administrator_credentials(uuid,boolean) TO hich_runtime;
REVOKE ALL ON FUNCTION platform.update_administrator_credential_state(uuid,text,bigint,bigint,boolean) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.update_administrator_credential_state(uuid,text,bigint,bigint,boolean) TO hich_runtime;
REVOKE ALL ON FUNCTION platform.begin_administrator_ceremony(uuid,uuid,text,text,text,uuid,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.begin_administrator_ceremony(uuid,uuid,text,text,text,uuid,text) TO hich_runtime;
REVOKE ALL ON FUNCTION platform.consume_administrator_ceremony(uuid,text,text,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.consume_administrator_ceremony(uuid,text,text,text) TO hich_runtime;
REVOKE ALL ON FUNCTION platform.finish_administrator_step_up(uuid,uuid,uuid,text,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.finish_administrator_step_up(uuid,uuid,uuid,text,text) TO hich_runtime;
REVOKE ALL ON FUNCTION platform.finish_administrator_login(uuid,uuid,uuid,text,text,text,text,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.finish_administrator_login(uuid,uuid,uuid,text,text,text,text,uuid) TO hich_runtime;
REVOKE ALL ON FUNCTION platform.finish_administrator_enrollment(uuid,text,text,text,text,text,bytea,bytea,text,text,uuid,bigint,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.finish_administrator_enrollment(uuid,text,text,text,text,text,bytea,bytea,text,text,uuid,bigint,uuid) TO hich_runtime;
CREATE FUNCTION platform.administrator_session_credential(p_session uuid,p_account uuid,p_binding text,p_hostname text)
RETURNS text LANGUAGE sql SECURITY DEFINER SET search_path=pg_catalog AS $$
 SELECT s.credential_id_digest FROM platform.platform_administrator_sessions s
 JOIN platform.accounts a ON a.id=s.account_id
 JOIN platform.platform_admin_credentials c ON c.account_id=a.id AND c.credential_id_digest=s.credential_id_digest
 WHERE s.id=p_session AND s.account_id=p_account AND s.session_binding_digest=p_binding
 AND s.hostname=p_hostname AND p_hostname='admin.hich.com' AND s.revoked_at IS NULL
 AND clock_timestamp()<s.expires_at AND a.status='ACTIVE' AND a.security_version=s.account_version
 AND c.status='ACTIVE' AND c.hardware_assured AND c.uv_verified
 AND NOT c.backup_eligible AND NOT c.backup_state AND a.email_verified AND a.privileged AND a.mfa_required
 AND s.last_access_at+INTERVAL '15 minutes'>clock_timestamp()
 AND EXISTS(SELECT 1 FROM platform.platform_account_roles r WHERE r.account_id=a.id AND r.active);
$$;
REVOKE ALL ON FUNCTION platform.administrator_session_credential(uuid,uuid,text,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.administrator_session_credential(uuid,uuid,text,text) TO hich_runtime;
CREATE FUNCTION platform.revoke_own_administrator_session(p_session uuid,p_account uuid,p_binding text,p_hostname text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 UPDATE platform.platform_administrator_sessions SET revoked_at=clock_timestamp()
 WHERE id=p_session AND account_id=p_account AND session_binding_digest=p_binding AND hostname=p_hostname
 AND revoked_at IS NULL;
 RETURN FOUND;
END; $$;
REVOKE ALL ON FUNCTION platform.revoke_own_administrator_session(uuid,uuid,text,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.revoke_own_administrator_session(uuid,uuid,text,text) TO hich_runtime;

CREATE OR REPLACE FUNCTION platform.authorize_platform_session(
    p_session uuid, p_account uuid, p_session_binding_digest text, p_hostname text, p_permission text)
RETURNS boolean LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    IF p_session_binding_digest IS NULL OR p_session_binding_digest !~ '^[0-9a-f]{64}$'
       OR p_hostname IS DISTINCT FROM 'admin.hich.com'
       OR p_permission IS NULL
    THEN RETURN false; END IF;

    PERFORM 1
    FROM platform.platform_administrator_sessions s
    JOIN platform.accounts a ON a.id=s.account_id
    JOIN platform.platform_admin_credentials credential ON credential.account_id=a.id
      AND credential.credential_id_digest=s.credential_id_digest
      AND credential.attestation_evidence_digest=s.attestation_evidence_digest
      AND credential.status='ACTIVE' AND credential.hardware_assured AND credential.uv_verified
      AND NOT credential.backup_eligible AND NOT credential.backup_state
    JOIN platform.platform_account_roles ar ON ar.account_id=a.id AND ar.active
    JOIN platform.authorization_role_permissions arp
      ON arp.scope='PLATFORM' AND arp.role_code=ar.role_code AND arp.permission_code=p_permission
    JOIN platform.authorization_permissions ap
      ON ap.scope='PLATFORM' AND ap.code=p_permission
    WHERE s.id=p_session AND s.account_id=p_account
      AND s.session_binding_digest=p_session_binding_digest
      AND s.hostname=p_hostname AND s.revoked_at IS NULL
      AND s.hardware_assurance='HARDWARE_ATTESTED'
      AND s.credential_id_digest ~ '^[0-9a-f]{64}$'
      AND s.attestation_evidence_digest ~ '^[0-9a-f]{64}$'
      AND s.attestation_verified_at <= s.created_at
      AND s.created_at + INTERVAL '8 hours' > clock_timestamp()
      AND s.last_access_at + INTERVAL '15 minutes' > clock_timestamp()
      AND s.expires_at > clock_timestamp()
      AND a.status='ACTIVE' AND a.email_verified AND a.privileged AND a.mfa_required
      AND a.security_version=s.account_version
    FOR UPDATE OF s,a,ar,arp,credential;
    IF NOT FOUND THEN RETURN false; END IF;

    UPDATE platform.platform_administrator_sessions
       SET last_access_at=clock_timestamp()
     WHERE id=p_session AND revoked_at IS NULL;
    RETURN FOUND;
END;
$$;


CREATE OR REPLACE FUNCTION platform.approve_registration_policy_change(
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
   AND details_digest=v_approval.details_digest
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

