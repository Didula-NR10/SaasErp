-- Fence factor changes without serializing ordinary operations of the same company.
CREATE FUNCTION platform.fence_tenant_assurance_change() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog,pg_temp AS $$
DECLARE old_key text;new_key text;key_value text;
BEGIN
 IF TG_OP='UPDATE' THEN
  IF TG_TABLE_NAME='account_totp' AND (to_jsonb(NEW)-'last_step'-'pending_ciphertext'-'pending_transaction')=(to_jsonb(OLD)-'last_step'-'pending_ciphertext'-'pending_transaction') THEN RETURN NEW;END IF;
  IF TG_TABLE_NAME='webauthn_credentials' AND (to_jsonb(NEW)-'signature_count'-'last_used')=(to_jsonb(OLD)-'signature_count'-'last_used') THEN RETURN NEW;END IF;
 END IF;
 IF TG_OP<>'INSERT' THEN old_key:='TENANT_FACTOR|'||OLD.company_id||'|'||OLD.account_id;END IF;
 IF TG_OP<>'DELETE' THEN new_key:='TENANT_FACTOR|'||NEW.company_id||'|'||NEW.account_id;END IF;
 FOR key_value IN SELECT DISTINCT value FROM unnest(ARRAY[old_key,new_key]) value WHERE value IS NOT NULL ORDER BY value LOOP
  IF NOT pg_try_advisory_xact_lock(hashtextextended(key_value,0)) THEN
   RAISE EXCEPTION USING ERRCODE='55P03',MESSAGE='Tenant assurance operation conflicts with an active transaction';END IF;
 END LOOP;
 IF TG_OP='DELETE' THEN RETURN OLD;ELSE RETURN NEW;END IF;
END;$$;
REVOKE ALL ON FUNCTION platform.fence_tenant_assurance_change() FROM PUBLIC;
CREATE TRIGGER tenant_totp_assurance_fence BEFORE INSERT OR UPDATE OR DELETE ON platform.account_totp
 FOR EACH ROW EXECUTE FUNCTION platform.fence_tenant_assurance_change();
CREATE TRIGGER tenant_webauthn_assurance_fence BEFORE INSERT OR UPDATE OR DELETE ON platform.webauthn_credentials
 FOR EACH ROW EXECUTE FUNCTION platform.fence_tenant_assurance_change();

CREATE OR REPLACE FUNCTION tenant_admission.authorize_tenant_operation(p_token uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE c platform.tenant_operation_contexts%ROWTYPE;p uuid;expected text;started timestamptz;remaining_ms integer;
BEGIN
 SELECT * INTO STRICT c FROM platform.tenant_operation_contexts WHERE token=p_token;
 expected:='hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't' END||'_r_'||replace(c.company_id::text,'-','')||'_g'||c.generation;
 IF expected IS NULL OR session_user<>expected OR c.backend_pid IS NOT NULL OR c.expires_at<=clock_timestamp() THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant context binding rejected';END IF;
 IF NOT pg_try_advisory_xact_lock_shared(hashtextextended('TENANT_FACTOR|'||c.company_id||'|'||c.account_id,0)) THEN
  RAISE EXCEPTION USING ERRCODE='55P03',MESSAGE='Tenant assurance change is in progress';END IF;
 -- Parent locks fence identity, membership, permission, entitlement and policy changes through commit.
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
 started:=tenant_admission.current_backend_start();
 UPDATE platform.tenant_operation_contexts SET backend_pid=pg_backend_pid(),backend_start=started,transaction_id=pg_current_xact_id()
 WHERE token=p_token AND backend_pid IS NULL AND expires_at>clock_timestamp();
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant context already consumed';END IF;
 remaining_ms:=greatest(1,floor(extract(epoch FROM c.expires_at-clock_timestamp())*1000)::integer);
 PERFORM set_config('transaction_timeout',remaining_ms||'ms',true);
 PERFORM set_config('statement_timeout',remaining_ms||'ms',true);
 PERFORM set_config('idle_in_transaction_session_timeout',remaining_ms||'ms',true);
 RETURN true;
END;$$;

-- Credential renewal is operational audit, not another financial event.
ALTER TABLE platform.tenant_provisioning_audit ALTER COLUMN event_id DROP NOT NULL;
ALTER TABLE platform.tenant_provisioning_audit ADD COLUMN job_kind text NOT NULL DEFAULT 'PROVISIONING' CHECK(job_kind IN ('PROVISIONING','RUNTIME_RENEWAL'));
ALTER TABLE platform.tenant_provisioning_audit ADD CONSTRAINT tenant_audit_event_scope CHECK((job_kind='PROVISIONING' AND event_id IS NOT NULL) OR(job_kind='RUNTIME_RENEWAL' AND event_id IS NULL));

CREATE INDEX tenant_attempt_recovery_due ON platform.tenant_provisioning_attempts(lease_until,company_id) WHERE state IN ('CLAIMED','EXECUTING','MIGRATED');
CREATE FUNCTION platform.tenant_claim_quarantined(p_event uuid,p_token uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 RETURN EXISTS(SELECT FROM billing.provisioning_outbox e JOIN billing.subscriptions s ON s.id=e.subscription_id
 JOIN platform.tenant_registry r ON r.company_id=s.company_id WHERE e.id=p_event AND e.state='PROCESSING'
 AND e.lease_token=p_token AND e.lease_until>clock_timestamp() AND r.state='QUARANTINED');
END;$$;
REVOKE ALL ON FUNCTION platform.tenant_claim_quarantined(uuid,uuid) FROM PUBLIC,hich_runtime;
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN IF EXISTS(SELECT FROM pg_roles WHERE rolname='hich_issuer_'||suffix) THEN
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.tenant_claim_quarantined(uuid,uuid) TO %I','hich_issuer_'||suffix);
END IF;END;$$;
