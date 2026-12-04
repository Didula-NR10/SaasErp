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
          AND m.security_version=v_token.membership_version AND NOT m.mfa_enrolled
          AND m.membership_status='ACTIVE'
          AND c.status='ACTIVE' AND NOT m.privileged AND m.auth_role<>'PLATFORM_ADMIN'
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
