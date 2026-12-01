CREATE OR REPLACE FUNCTION platform.register_customer(
    p_id uuid,p_email text,p_password_hash text,p_hostname text,
    p_token_digest text,p_encrypted_delivery text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_policy platform.registration_policy%ROWTYPE; v_account uuid;
BEGIN
    IF p_id IS NULL OR p_email IS NULL OR p_email !~ '^[^[:space:]@]+@[^[:space:]@]+$'
       OR p_password_hash IS NULL OR p_password_hash NOT LIKE '$argon2id$%'
       OR p_hostname IS NULL OR p_hostname !~ '^[a-z0-9]+([.-][a-z0-9]+)*$'
       OR p_token_digest IS NULL OR p_token_digest !~ '^[0-9a-f]{64}$'
       OR p_encrypted_delivery IS NULL OR pg_catalog.octet_length(p_encrypted_delivery)>8192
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
    INSERT INTO platform.account_tokens(
        digest,account_id,purpose,hostname,intended_email,account_version)
    SELECT p_token_digest,a.id,'EMAIL_VERIFY',p_hostname,a.normalized_email,a.security_version
    FROM platform.accounts a WHERE a.id=v_account;
    INSERT INTO platform.security_notifications(
        id,account_id,kind,encrypted_delivery,delivery_hostname,recipient_email)
    VALUES(pg_catalog.gen_random_uuid(),v_account,'EMAIL_VERIFY',p_encrypted_delivery,p_hostname,p_email);
    RETURN true;
END;
$$;

REVOKE ALL ON FUNCTION platform.customer_registration_policy() FROM PUBLIC,hich_runtime;
CREATE FUNCTION platform.customer_registration_policy(
    p_session uuid,p_actor uuid,p_binding_digest text,p_hostname text)
RETURNS TABLE(manual_approval_required boolean,version bigint,updated_at timestamptz,updated_by uuid)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    IF NOT platform.authorize_platform_session(
        p_session,p_actor,p_binding_digest,p_hostname,'platform.registration.policy.read') THEN
        RETURN;
    END IF;
    RETURN QUERY SELECT p.manual_approval_required,p.version,p.updated_at,p.updated_by
    FROM platform.registration_policy p WHERE p.singleton;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Registration policy unavailable';
    END IF;
END;
$$;
REVOKE ALL ON FUNCTION platform.customer_registration_policy(uuid,uuid,text,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.customer_registration_policy(uuid,uuid,text,text) TO hich_runtime;
