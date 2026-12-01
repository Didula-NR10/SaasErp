ALTER TABLE platform.platform_admin_credentials
    ADD COLUMN credential_id bytea;

UPDATE platform.platform_admin_credentials
SET credential_id=decode(repeat('a',32),'hex')
WHERE credential_id IS NULL;

ALTER TABLE platform.platform_admin_credentials
    ALTER COLUMN credential_id SET NOT NULL,
    ADD CONSTRAINT platform_admin_credentials_credential_id_len
        CHECK(octet_length(credential_id) BETWEEN 16 AND 1023);

CREATE UNIQUE INDEX platform_admin_credentials_raw_id_idx
    ON platform.platform_admin_credentials(credential_id);

DROP FUNCTION platform.complete_first_administrator_bootstrap(text,uuid,text,text,text,bytea,text,text,uuid,uuid);
CREATE FUNCTION platform.complete_first_administrator_bootstrap(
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

DROP FUNCTION platform.accept_administrator_invitation(uuid,text,uuid,text,text,bytea,text,text,uuid,uuid);
CREATE FUNCTION platform.accept_administrator_invitation(
 p_invitation uuid,p_token_digest text,p_account uuid,p_password_hash text,
 p_credential_id_digest text,p_credential_id bytea,p_public_key_cose bytea,
 p_attestation_digest text,p_attestation_format text,p_aaguid uuid,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_invitation platform.platform_admin_invitations%ROWTYPE;
        v_credential uuid:=pg_catalog.gen_random_uuid();
BEGIN
 SELECT * INTO v_invitation FROM platform.platform_admin_invitations
 WHERE id=p_invitation AND token_digest=p_token_digest AND status='PENDING' FOR UPDATE;
 IF NOT FOUND OR clock_timestamp()>=v_invitation.expires_at THEN RETURN false; END IF;
 IF p_account IS NULL OR p_password_hash IS NULL OR p_password_hash NOT LIKE '$argon2id$%'
    OR p_credential_id IS NULL OR octet_length(p_credential_id) NOT BETWEEN 16 AND 1023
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
   id,account_id,credential_id,credential_id_digest,public_key_cose,attestation_evidence_digest,
   attestation_format,uv_verified,backup_eligible,backup_state,hardware_assured,aaguid,status)
 VALUES(v_credential,p_account,p_credential_id,p_credential_id_digest,p_public_key_cose,p_attestation_digest,
   p_attestation_format,true,false,false,true,p_aaguid,'ACTIVE');
 UPDATE platform.platform_admin_invitations SET status='ACCEPTED',account_id=p_account,consumed_at=clock_timestamp()
 WHERE id=p_invitation;
 PERFORM platform.record_security_audit(p_account,NULL,'ROLE_CHANGED','ACCOUNT',
   p_account::text,'SUCCEEDED',p_correlation);
 RETURN true;
END;
$$;

REVOKE ALL ON FUNCTION platform.complete_first_administrator_bootstrap(
 text,uuid,text,text,text,bytea,bytea,text,text,uuid,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.complete_first_administrator_bootstrap(
 text,uuid,text,text,text,bytea,bytea,text,text,uuid,uuid) TO hich_runtime;
REVOKE ALL ON FUNCTION platform.accept_administrator_invitation(
 uuid,text,uuid,text,text,bytea,bytea,text,text,uuid,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.accept_administrator_invitation(
 uuid,text,uuid,text,text,bytea,bytea,text,text,uuid,uuid) TO hich_runtime;
