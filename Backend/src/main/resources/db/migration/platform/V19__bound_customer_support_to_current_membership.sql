-- Customer support mutations are bound to a current, active customer session
-- and the current account/membership/company security snapshots.

CREATE OR REPLACE FUNCTION platform.authorize_customer_session(
 p_session uuid,p_account uuid,p_hostname text,p_company uuid)
RETURNS boolean LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF p_session IS NULL OR p_account IS NULL OR p_hostname IS NULL THEN RETURN false; END IF;
 PERFORM 1
 FROM platform.authentication_sessions s
 JOIN platform.accounts a ON a.id=s.account_id
 JOIN platform.auth_companies c ON c.id=s.company_id
 JOIN platform.company_memberships m ON m.account_id=a.id AND m.company_id=c.id
 WHERE s.id=p_session AND s.account_id=p_account
   AND s.hostname=p_hostname AND s.revoked_at IS NULL
   AND s.created_at+CASE WHEN s.privileged_session THEN INTERVAL '8 hours' ELSE INTERVAL '12 hours' END>clock_timestamp()
   AND s.privileged_session=false
   AND a.status='ACTIVE' AND a.email_verified AND NOT a.privileged
   AND a.security_version=s.account_version
   AND m.membership_status='ACTIVE' AND NOT m.privileged
   AND m.security_version=s.membership_version
   AND c.status='ACTIVE' AND c.entitled
   AND c.security_version=s.company_version
   AND c.hostname=s.hostname
   AND (p_company IS NULL OR s.company_id=p_company);
 RETURN FOUND;
END;
$$;

REVOKE ALL ON FUNCTION platform.authorize_customer_session(uuid,uuid,text,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.authorize_customer_session(uuid,uuid,text,uuid) TO hich_runtime;
