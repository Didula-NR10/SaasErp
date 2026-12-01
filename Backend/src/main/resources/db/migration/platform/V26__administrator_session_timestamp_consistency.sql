-- Capture the session lifetime boundary once.
CREATE OR REPLACE FUNCTION platform.create_platform_administrator_session(
 p_session uuid,p_account uuid,p_binding_digest text,p_hostname text,p_credential_digest text,
 p_attestation_digest text,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_account platform.accounts%ROWTYPE; v_credential platform.platform_admin_credentials%ROWTYPE;
 v_now timestamptz:=clock_timestamp();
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
   p_credential_digest,p_attestation_digest,v_now,
   v_now,v_now,v_now+INTERVAL '8 hours');
 UPDATE platform.platform_admin_credentials SET last_used_at=clock_timestamp() WHERE id=v_credential.id;
 PERFORM platform.record_security_audit(p_account,NULL,'LOGIN_SUCCEEDED','SESSION',
   p_session::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;


