-- Spring Security 7.2 authenticates using the attested credential data in the original attestation object.
-- Legacy declared credentials without verified registration evidence remain ineligible.
ALTER TABLE platform.platform_admin_credentials
 ADD COLUMN attestation_object bytea,
 ADD COLUMN attestation_client_data_json bytea,
 ADD CONSTRAINT administrator_registration_evidence_sizes CHECK(
   (attestation_object IS NULL AND attestation_client_data_json IS NULL)
   OR (octet_length(attestation_object) BETWEEN 1 AND 32768
       AND octet_length(attestation_client_data_json) BETWEEN 1 AND 16384));
REVOKE ALL ON FUNCTION platform.finish_administrator_enrollment(uuid,text,text,text,text,text,bytea,bytea,text,text,uuid,bigint,uuid)
 FROM PUBLIC,hich_runtime;
CREATE FUNCTION platform.finish_administrator_enrollment(p_ceremony uuid,p_purpose text,p_context text,
 p_email text,p_password text,p_credential_digest text,p_credential bytea,p_key bytea,
 p_attestation text,p_format text,p_aaguid uuid,p_counter bigint,p_attestation_object bytea,p_client_data bytea,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_account uuid; v_actor text:=current_setting('hich.security.actor_id',true);
BEGIN
 SELECT account_id INTO v_account FROM platform.administrator_ceremonies WHERE id=p_ceremony;
 IF v_account IS NULL OR EXISTS(SELECT 1 FROM platform.accounts WHERE id=v_account) THEN RETURN false; END IF;
 PERFORM set_config('hich.security.actor_id',v_account::text,true);
 IF p_attestation_object IS NULL OR p_client_data IS NULL THEN RETURN false; END IF;
 IF NOT platform.finish_administrator_enrollment(p_ceremony,p_purpose,p_context,p_email,p_password,
   p_credential_digest,p_credential,p_key,p_attestation,p_format,p_aaguid,p_counter,p_correlation)
 THEN
   PERFORM set_config('hich.security.actor_id',COALESCE(v_actor,''),true);
   RETURN false;
 END IF;
 UPDATE platform.platform_admin_credentials
 SET attestation_object=p_attestation_object,attestation_client_data_json=p_client_data
 WHERE credential_id_digest=p_credential_digest;
 PERFORM set_config('hich.security.actor_id',COALESCE(v_actor,''),true);
 RETURN true;
END; $$;
REVOKE ALL ON FUNCTION platform.finish_administrator_enrollment(uuid,text,text,text,text,text,bytea,bytea,text,text,uuid,bigint,bytea,bytea,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.finish_administrator_enrollment(uuid,text,text,text,text,text,bytea,bytea,text,text,uuid,bigint,bytea,bytea,uuid) TO hich_runtime;
CREATE OR REPLACE FUNCTION platform.eligible_administrator_credentials(p_account uuid,p_lock boolean DEFAULT false)
RETURNS SETOF platform.platform_admin_credentials
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF p_lock THEN
  RETURN QUERY SELECT c.* FROM platform.platform_admin_credentials c
   WHERE c.account_id=p_account AND c.status='ACTIVE' AND c.uv_verified AND c.hardware_assured
    AND NOT c.backup_eligible AND NOT c.backup_state
    AND c.attestation_object IS NOT NULL AND c.attestation_client_data_json IS NOT NULL
   ORDER BY c.id FOR UPDATE;
 ELSE
  RETURN QUERY SELECT c.* FROM platform.platform_admin_credentials c
   WHERE c.account_id=p_account AND c.status='ACTIVE' AND c.uv_verified AND c.hardware_assured
    AND NOT c.backup_eligible AND NOT c.backup_state
    AND c.attestation_object IS NOT NULL AND c.attestation_client_data_json IS NOT NULL ORDER BY c.id;
 END IF;
END; $$;
CREATE OR REPLACE FUNCTION platform.administrator_session_credential(p_session uuid,p_account uuid,p_binding text,p_hostname text)
RETURNS text LANGUAGE sql SECURITY DEFINER SET search_path=pg_catalog AS $$
 SELECT s.credential_id_digest FROM platform.platform_administrator_sessions s
 JOIN platform.accounts a ON a.id=s.account_id
 JOIN platform.platform_admin_credentials c ON c.account_id=a.id AND c.credential_id_digest=s.credential_id_digest
 WHERE s.id=p_session AND s.account_id=p_account AND s.session_binding_digest=p_binding
 AND s.hostname=p_hostname AND p_hostname='admin.hich.com' AND s.revoked_at IS NULL
 AND clock_timestamp()<s.expires_at AND a.status='ACTIVE' AND a.security_version=s.account_version
 AND c.attestation_object IS NOT NULL AND c.attestation_client_data_json IS NOT NULL
 AND c.status='ACTIVE' AND c.hardware_assured AND c.uv_verified
 AND NOT c.backup_eligible AND NOT c.backup_state AND a.email_verified AND a.privileged AND a.mfa_required
 AND s.last_access_at+INTERVAL '15 minutes'>clock_timestamp()
 AND EXISTS(SELECT 1 FROM platform.platform_account_roles r WHERE r.account_id=a.id AND r.active);
$$;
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
      AND credential.attestation_object IS NOT NULL AND credential.attestation_client_data_json IS NOT NULL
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
   AND attestation_object IS NOT NULL AND attestation_client_data_json IS NOT NULL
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


