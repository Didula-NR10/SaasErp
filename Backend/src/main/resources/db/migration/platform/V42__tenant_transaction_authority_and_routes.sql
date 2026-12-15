CREATE FUNCTION platform.authorize_tenant_session(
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
      AND (platform.company_has_paid_access(c.id) OR p_permission IN (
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
    FOR SHARE OF s,a,m,c,rp NOWAIT;
    RETURN FOUND;
END;
$$;


REVOKE ALL ON FUNCTION platform.authorize_tenant_session(uuid,uuid,uuid,text,text) FROM PUBLIC,hich_runtime;
-- Server-minted, short-lived authority bound on the actual tenant connection/transaction.
CREATE TABLE platform.tenant_operation_contexts (
 token uuid PRIMARY KEY DEFAULT gen_random_uuid(),session_id uuid NOT NULL,account_id uuid NOT NULL,
 company_id uuid NOT NULL,hostname text NOT NULL,product_code text NOT NULL,permission_code text NOT NULL,
 generation bigint NOT NULL,period_id uuid NOT NULL,expires_at timestamptz NOT NULL,
 backend_pid integer,backend_start timestamptz,transaction_id xid8,
 issued_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX tenant_context_expiry ON platform.tenant_operation_contexts(expires_at);
REVOKE ALL ON platform.tenant_operation_contexts FROM PUBLIC,hich_runtime;
CREATE FUNCTION platform.published_tenant_host(p_host text) RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
 SELECT EXISTS(SELECT FROM platform.tenant_host_reservations h JOIN platform.auth_companies c ON c.id=h.company_id
 WHERE h.hostname=p_host AND c.hostname=h.hostname AND h.state IN ('VERIFIED_PORTAL','ERP_PUBLISHED'));
$$;
CREATE FUNCTION platform.tenant_erp_route(p_host text,p_product text) RETURNS uuid
LANGUAGE sql VOLATILE SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
 SELECT r.company_id FROM platform.tenant_registry r
 JOIN platform.tenant_host_reservations h ON h.company_id=r.company_id AND h.state='ERP_PUBLISHED' AND h.hostname=p_host
 JOIN platform.auth_companies c ON c.id=r.company_id AND c.hostname=p_host AND c.status='ACTIVE'
 JOIN platform.tenant_product_resources pr ON pr.company_id=r.company_id AND pr.product_code=p_product AND pr.state='READY'
 JOIN platform.catalog_products p ON p.code=pr.product_code AND p.availability='AVAILABLE' AND p.provisioning_supported
 WHERE r.state='BASE_READY' AND EXISTS(SELECT FROM billing.subscription_periods sp WHERE sp.company_id=r.company_id AND sp.product_id=p.id
 AND sp.state='ALLOCATED' AND sp.valid_from<=clock_timestamp() AND sp.valid_until>clock_timestamp())
 AND EXISTS(SELECT FROM platform.tenant_runtime_credentials k WHERE k.company=r.company_id AND k.state='ACTIVE' AND k.expires_at>clock_timestamp());
$$;
CREATE FUNCTION platform.issue_tenant_operation_context(p_session uuid,p_account uuid,p_company uuid,p_host text,p_product text,p_permission text) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE answer uuid;period record;generation bigint;until_time timestamptz;
 suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR session_user<>'hich_runtime_'||suffix OR p_permission IS NULL OR p_permission !~ '^erp\.[a-z]+\.[a-z]+$'
 OR p_product NOT IN ('mobile_shop','salon') OR platform.tenant_erp_route(p_host,p_product) IS DISTINCT FROM p_company
 OR NOT platform.authorize_tenant_session(p_session,p_account,p_company,p_host,p_permission) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Current tenant operation authority rejected';END IF;
 SELECT sp.id,sp.valid_until INTO STRICT period FROM billing.subscription_periods sp JOIN platform.catalog_products p ON p.id=sp.product_id
 WHERE sp.company_id=p_company AND p.code=p_product AND sp.state='ALLOCATED' AND sp.valid_from<=clock_timestamp() AND sp.valid_until>clock_timestamp();
 SELECT k.generation,least(k.expires_at,period.valid_until,clock_timestamp()+interval '15 seconds',s.created_at+
 CASE WHEN s.privileged_session THEN interval '8 hours' ELSE interval '12 hours' END) INTO STRICT generation,until_time
 FROM platform.tenant_runtime_credentials k JOIN platform.authentication_sessions s ON s.id=p_session
 WHERE k.company=p_company AND k.state='ACTIVE';
 PERFORM pg_advisory_xact_lock(hashtextextended('TENANT_CONTEXT|'||p_company,0));
 DELETE FROM platform.tenant_operation_contexts WHERE token IN (SELECT token FROM platform.tenant_operation_contexts
 WHERE expires_at<clock_timestamp()-interval '15 seconds' ORDER BY expires_at LIMIT 128 FOR UPDATE SKIP LOCKED);
 IF (SELECT count(*) FROM platform.tenant_operation_contexts WHERE company_id=p_company AND expires_at>clock_timestamp())>=1024 THEN
  RAISE EXCEPTION USING ERRCODE='53300',MESSAGE='Tenant operation admission exhausted';END IF;
 INSERT INTO platform.tenant_operation_contexts(session_id,account_id,company_id,hostname,product_code,permission_code,generation,period_id,expires_at)
 VALUES(p_session,p_account,p_company,p_host,p_product,p_permission,generation,period.id,until_time) RETURNING token INTO answer;
 RETURN answer;
END;$$;
CREATE FUNCTION tenant_admission.authorize_tenant_operation(p_token uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE c platform.tenant_operation_contexts%ROWTYPE;p uuid;expected text;started timestamptz;remaining_ms integer;
BEGIN
 SELECT * INTO STRICT c FROM platform.tenant_operation_contexts WHERE token=p_token;
 expected:='hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't' END||'_r_'||replace(c.company_id::text,'-','')||'_g'||c.generation;
 IF expected IS NULL OR session_user<>expected OR c.backend_pid IS NOT NULL OR c.expires_at<=clock_timestamp() THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant context binding rejected';END IF;
 -- Parent locks also fence enrollment/factor and membership changes through commit.
 PERFORM FROM platform.accounts WHERE id=c.account_id FOR SHARE NOWAIT;
 PERFORM FROM platform.auth_companies WHERE id=c.company_id FOR SHARE NOWAIT;
 PERFORM FROM platform.company_memberships WHERE account_id=c.account_id AND company_id=c.company_id FOR SHARE NOWAIT;
 PERFORM FROM platform.authorization_role_permissions rp JOIN platform.company_memberships m ON m.auth_role=rp.role_code
 WHERE m.account_id=c.account_id AND m.company_id=c.company_id AND rp.scope='COMPANY' AND rp.permission_code=c.permission_code FOR SHARE OF rp NOWAIT;
 SELECT id INTO STRICT p FROM platform.catalog_products WHERE code=c.product_code AND availability='AVAILABLE' AND provisioning_supported FOR SHARE NOWAIT;
 PERFORM FROM billing.subscription_periods WHERE id=c.period_id AND product_id=p AND company_id=c.company_id AND state='ALLOCATED'
 AND valid_from<=clock_timestamp() AND valid_until>clock_timestamp() FOR SHARE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant entitlement expired';END IF;
 PERFORM FROM platform.tenant_registry WHERE company_id=c.company_id AND state='BASE_READY' FOR SHARE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant foundation unavailable';END IF;
 PERFORM FROM platform.tenant_product_resources WHERE company_id=c.company_id AND product_code=c.product_code AND state='READY' FOR SHARE NOWAIT;
 IF NOT FOUND OR platform.tenant_erp_route(c.hostname,c.product_code) IS DISTINCT FROM c.company_id
 OR NOT platform.authorize_tenant_session(c.session_id,c.account_id,c.company_id,c.hostname,c.permission_code) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Current tenant transaction authority rejected';END IF;
 PERFORM FROM platform.tenant_runtime_credentials WHERE company=c.company_id AND generation=c.generation AND state='ACTIVE' AND expires_at>clock_timestamp() FOR SHARE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant credential generation rejected';END IF;
 SELECT backend_start INTO STRICT started FROM pg_stat_activity WHERE pid=pg_backend_pid();
 UPDATE platform.tenant_operation_contexts SET backend_pid=pg_backend_pid(),backend_start=started,transaction_id=pg_current_xact_id()
 WHERE token=p_token AND backend_pid IS NULL AND expires_at>clock_timestamp();
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant context already consumed';END IF;
 remaining_ms:=greatest(1,floor(extract(epoch FROM c.expires_at-clock_timestamp())*1000)::integer);
 PERFORM set_config('transaction_timeout',remaining_ms||'ms',true);
 PERFORM set_config('statement_timeout',remaining_ms||'ms',true);
 PERFORM set_config('idle_in_transaction_session_timeout',remaining_ms||'ms',true);
 RETURN true;
END;$$;
CREATE FUNCTION platform.guard_tenant_operation_commit() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE c platform.tenant_operation_contexts%ROWTYPE;started timestamptz;
BEGIN
 SELECT * INTO STRICT c FROM platform.tenant_operation_contexts WHERE token=NEW.token;
 SELECT backend_start INTO STRICT started FROM pg_stat_activity WHERE pid=pg_backend_pid();
 IF c.backend_pid IS DISTINCT FROM pg_backend_pid() OR c.backend_start IS DISTINCT FROM started
 OR c.transaction_id IS DISTINCT FROM pg_current_xact_id() OR c.expires_at<=clock_timestamp()
 OR NOT platform.authorize_tenant_session(c.session_id,c.account_id,c.company_id,c.hostname,c.permission_code)
 OR platform.tenant_erp_route(c.hostname,c.product_code) IS DISTINCT FROM c.company_id
 OR NOT EXISTS(SELECT FROM platform.tenant_runtime_credentials WHERE company=c.company_id AND generation=c.generation AND state='ACTIVE' AND expires_at>clock_timestamp()) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant authority expired before commit';END IF;
 RETURN NULL;
END;$$;
CREATE CONSTRAINT TRIGGER tenant_authority_at_commit AFTER UPDATE ON platform.tenant_operation_contexts
 DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION platform.guard_tenant_operation_commit();
REVOKE ALL ON FUNCTION platform.published_tenant_host(text),platform.tenant_erp_route(text,text),
 platform.issue_tenant_operation_context(uuid,uuid,uuid,text,text,text),tenant_admission.authorize_tenant_operation(uuid),
 platform.guard_tenant_operation_commit() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.published_tenant_host(text),platform.tenant_erp_route(text,text),
 platform.issue_tenant_operation_context(uuid,uuid,uuid,text,text,text) TO hich_runtime;
