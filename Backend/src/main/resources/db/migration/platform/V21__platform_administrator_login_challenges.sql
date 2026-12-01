CREATE TABLE platform.platform_admin_login_challenges (
    id uuid PRIMARY KEY,
    account_id uuid NOT NULL REFERENCES platform.accounts(id),
    credential_id_digest char(64) NOT NULL CHECK(credential_id_digest ~ '^[0-9a-f]{64}$'),
    challenge_digest char(64) NOT NULL CHECK(challenge_digest ~ '^[0-9a-f]{64}$'),
    binding_digest char(64) NOT NULL CHECK(binding_digest ~ '^[0-9a-f]{64}$'),
    hostname varchar(253) NOT NULL CHECK(hostname='admin.hich.com'),
    options_json text NOT NULL CHECK(octet_length(options_json)<=65536),
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    CHECK(expires_at>created_at)
);
CREATE INDEX platform_admin_login_challenges_account_idx
    ON platform.platform_admin_login_challenges(account_id,expires_at);

CREATE FUNCTION platform.begin_platform_admin_login_challenge(
 p_id uuid,p_account uuid,p_credential_digest text,p_binding_digest text,
 p_hostname text,p_challenge_digest text,p_options text,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF p_id IS NULL OR p_account IS NULL OR p_credential_digest IS NULL
    OR p_binding_digest IS NULL OR p_hostname<>'admin.hich.com'
    OR p_challenge_digest IS NULL OR p_options IS NULL
    OR octet_length(p_options)>65536 OR p_correlation IS NULL THEN RETURN false; END IF;
 IF NOT EXISTS(
   SELECT 1 FROM platform.accounts a
   JOIN platform.platform_account_roles r ON r.account_id=a.id AND r.active
   JOIN platform.platform_admin_credentials c ON c.account_id=a.id
     AND c.credential_id_digest=p_credential_digest AND c.status='ACTIVE'
     AND c.uv_verified AND c.hardware_assured
   WHERE a.id=p_account AND a.status='ACTIVE' AND a.email_verified
     AND a.privileged AND a.mfa_required
 ) THEN RETURN false; END IF;
 INSERT INTO platform.platform_admin_login_challenges(
   id,account_id,credential_id_digest,challenge_digest,binding_digest,hostname,options_json,expires_at)
 VALUES(p_id,p_account,p_credential_digest,p_challenge_digest,p_binding_digest,p_hostname,
   p_options,clock_timestamp()+INTERVAL '2 minutes');
 RETURN true;
END;
$$;

CREATE FUNCTION platform.consume_platform_admin_login_challenge(
 p_id uuid,p_account uuid,p_credential_digest text,p_binding_digest text,p_hostname text)
RETURNS text LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE v_options text;
BEGIN
 UPDATE platform.platform_admin_login_challenges c
 SET consumed_at=clock_timestamp()
 WHERE c.id=p_id AND c.account_id=p_account
   AND c.credential_id_digest=p_credential_digest
   AND c.binding_digest=p_binding_digest AND c.hostname=p_hostname
   AND c.consumed_at IS NULL AND clock_timestamp()<c.expires_at
 RETURNING c.options_json INTO v_options;
 RETURN v_options;
END;
$$;

REVOKE ALL ON TABLE platform.platform_admin_login_challenges FROM PUBLIC,hich_runtime;
REVOKE ALL ON FUNCTION platform.begin_platform_admin_login_challenge(uuid,uuid,text,text,text,text,text,uuid),
 platform.consume_platform_admin_login_challenge(uuid,uuid,text,text,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.begin_platform_admin_login_challenge(uuid,uuid,text,text,text,text,text,uuid),
 platform.consume_platform_admin_login_challenge(uuid,uuid,text,text,text) TO hich_runtime;
