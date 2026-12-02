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
      AND c.status='ACTIVE'
      AND (c.entitled OR p_permission IN (
          'company.billing.read','company.billing.purchase','company.billing.cancel'))
      AND c.hostname=s.hostname AND c.security_version=s.company_version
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

CREATE OR REPLACE FUNCTION platform.lock_mfa_transaction_state(p_id uuid,p_binding_hash text,p_hostname text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    PERFORM 1
    FROM platform.mfa_transactions t
    JOIN platform.accounts a ON a.id=t.account_id
    JOIN platform.company_memberships m ON m.account_id=a.id AND m.company_id=t.company_id
    JOIN platform.auth_companies c ON c.id=m.company_id
    WHERE t.id=p_id AND t.binding_hash=p_binding_hash AND t.hostname=p_hostname AND c.hostname=t.hostname
      AND NOT t.completed AND pg_catalog.clock_timestamp()<t.expires_at AND t.attempts<=10
      AND a.status='ACTIVE' AND a.email_verified
      AND m.membership_status IN ('ACTIVE','PENDING_ENROLLMENT')
      AND c.status='ACTIVE' AND a.security_version=t.account_version
      AND m.security_version=t.membership_version AND c.security_version=t.company_version
      AND (NOT t.initial_enrollment OR t.recovery_only OR m.membership_status='PENDING_ENROLLMENT'
          OR pg_catalog.clock_timestamp()<m.mfa_enrollment_until)
    FOR UPDATE OF a,c,m,t;
    RETURN FOUND;
END;
$$;
