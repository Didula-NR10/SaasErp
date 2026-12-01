-- Authorize enrollment challenge issuance before allocating server state.
CREATE FUNCTION platform.administrator_enrollment_authorized(p_purpose text,p_token text,p_invitation uuid,p_email text)
RETURNS boolean LANGUAGE sql SECURITY DEFINER SET search_path=pg_catalog AS $$
 SELECT CASE p_purpose
 WHEN 'BOOTSTRAP' THEN EXISTS(SELECT 1 FROM platform.platform_bootstrap_authorizations
  WHERE token_digest=p_token AND status='PENDING' AND expires_at>clock_timestamp())
  AND NOT EXISTS(SELECT 1 FROM platform.platform_account_roles WHERE role_code='PLATFORM_SUPER_ADMIN' AND active)
 WHEN 'INVITATION' THEN EXISTS(SELECT 1 FROM platform.platform_admin_invitations
  WHERE id=p_invitation AND token_digest=p_token AND target_email=p_email
  AND status='PENDING' AND expires_at>clock_timestamp())
 ELSE false END;
$$;
REVOKE ALL ON FUNCTION platform.administrator_enrollment_authorized(text,text,uuid,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.administrator_enrollment_authorized(text,text,uuid,text) TO hich_runtime;

-- PostgreSQL base64 wraps long credential IDs; remove the line breaks.
CREATE OR REPLACE FUNCTION platform.finish_administrator_login(p_challenge uuid,p_session uuid,p_account uuid,
 p_binding text,p_hostname text,p_credential text,p_attestation text,p_correlation uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 PERFORM 1 FROM platform.platform_admin_login_challenges
 WHERE id=p_challenge AND account_id=p_account AND consumed_at IS NOT NULL
 AND expires_at>clock_timestamp() AND options_json::jsonb->'allowCredentials' @>
 jsonb_build_array(jsonb_build_object('id',rtrim(translate(encode(
  (SELECT credential_id FROM platform.platform_admin_credentials WHERE account_id=p_account
   AND credential_id_digest=p_credential),'base64'),E'+/\n','-_'),'='))) FOR UPDATE;
 IF NOT FOUND THEN RETURN false; END IF;
 IF EXISTS(SELECT 1 FROM platform.platform_administrator_sessions WHERE id=p_challenge) THEN RETURN false; END IF;
 -- Use the challenge UUID as the unique session UUID to prevent repeated finalization.
 IF p_session<>p_challenge THEN RETURN false; END IF;
 RETURN platform.create_platform_administrator_session(p_session,p_account,p_binding,p_hostname,
  p_credential,p_attestation,p_correlation);
END; $$;
