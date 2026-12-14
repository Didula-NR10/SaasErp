-- Reuse the existing financial outbox/period workflow; no second allocation queue.
CREATE TABLE billing.tenant_activation_receipts (
 event_id uuid PRIMARY KEY,claim_token uuid NOT NULL,attempt_id uuid NOT NULL UNIQUE,
 company_id uuid NOT NULL,product_code text NOT NULL,generation bigint NOT NULL,
 result text NOT NULL CHECK(result IN ('COMPLETED','REVIEW')),period_id uuid NOT NULL,
 valid_from timestamptz,valid_until timestamptz,hostname text NOT NULL,route text NOT NULL,
 manifest_digest text NOT NULL,created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 CHECK((result='COMPLETED' AND valid_until-valid_from=interval '720 hours' AND valid_from IS NOT NULL AND valid_until IS NOT NULL)
 OR(result='REVIEW' AND valid_from IS NULL AND valid_until IS NULL))
);
REVOKE ALL ON billing.tenant_activation_receipts FROM PUBLIC,hich_runtime;
CREATE FUNCTION billing.guard_tenant_receipt() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Activation receipt is immutable';END;$$;
CREATE TRIGGER tenant_receipt_immutable BEFORE UPDATE OR DELETE ON billing.tenant_activation_receipts
 FOR EACH ROW EXECUTE FUNCTION billing.guard_tenant_receipt();
CREATE FUNCTION billing.lock_tenant_activation_authority(p_event uuid,p_token uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE ids record;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT s.id subscription,s.company_id,s.product_id,sp.id period,sp.order_id,sp.plan_version_id,o.account_id,v.plan_family_id
 INTO STRICT ids FROM billing.provisioning_outbox e JOIN billing.subscriptions s ON s.id=e.subscription_id
 JOIN billing.subscription_periods sp ON sp.subscription_id=s.id AND sp.state='PENDING_READINESS'
 JOIN billing.orders o ON o.id=sp.order_id JOIN platform.catalog_plan_versions v ON v.id=sp.plan_version_id
 WHERE e.id=p_event AND sp.sequence=(SELECT max(x.sequence) FROM billing.subscription_periods x WHERE x.subscription_id=s.id AND x.state<>'REVIEW');
 IF NOT pg_try_advisory_xact_lock(hashtextextended('PROVISIONING|'||p_event,0))
 OR NOT pg_try_advisory_xact_lock(hashtextextended('SUBSCRIPTION|'||ids.company_id||'|'||ids.product_id,0)) THEN
  RAISE EXCEPTION USING ERRCODE='55P03',MESSAGE='Activation authority busy';END IF;
 PERFORM FROM platform.accounts WHERE id=ids.account_id FOR UPDATE NOWAIT;
 PERFORM FROM platform.auth_companies WHERE id=ids.company_id FOR UPDATE NOWAIT;
 PERFORM FROM platform.company_memberships WHERE account_id=ids.account_id AND company_id=ids.company_id FOR UPDATE NOWAIT;
 PERFORM FROM platform.catalog_products WHERE id=ids.product_id FOR UPDATE NOWAIT;
 PERFORM FROM platform.company_profiles WHERE company_id=ids.company_id FOR UPDATE NOWAIT;
 PERFORM FROM platform.catalog_plan_families WHERE id=ids.plan_family_id FOR UPDATE NOWAIT;
 PERFORM FROM platform.catalog_plan_versions WHERE id=ids.plan_version_id FOR UPDATE NOWAIT;
 PERFORM FROM billing.orders WHERE id=ids.order_id FOR UPDATE NOWAIT;
 PERFORM FROM billing.payment_transactions WHERE order_id=ids.order_id ORDER BY id FOR UPDATE NOWAIT;
 PERFORM FROM billing.subscriptions WHERE id=ids.subscription FOR UPDATE NOWAIT;
 PERFORM FROM billing.subscription_periods WHERE subscription_id=ids.subscription ORDER BY sequence FOR UPDATE NOWAIT;
 PERFORM FROM billing.provisioning_outbox WHERE id=p_event AND state='PROCESSING' AND lease_token=p_token AND lease_until>clock_timestamp() FOR UPDATE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Activation claim is stale';END IF;
END;$$;
CREATE FUNCTION billing.claim_tenant_work(p_worker uuid)
RETURNS TABLE(event_id uuid,claim_token uuid)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE candidate record;token uuid;
BEGIN
 PERFORM platform.provisioning_identity('provisioner');
 IF NOT EXISTS(SELECT FROM platform.tenant_workers w JOIN pg_stat_activity b ON b.pid=w.backend_pid AND b.backend_start=w.backend_start
 WHERE w.id=p_worker AND b.pid=pg_backend_pid() AND b.usename=session_user) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Worker session is not registered';END IF;
 FOR candidate IN SELECT * FROM billing.pending_provisioning_events(25) LOOP
  IF NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_CLAIM|'||candidate.company_id,0)) THEN CONTINUE;END IF;
  IF EXISTS(SELECT FROM billing.provisioning_outbox oe JOIN billing.subscriptions os ON os.id=oe.subscription_id WHERE os.company_id=candidate.company_id AND oe.state='PROCESSING' AND oe.lease_until>clock_timestamp()) THEN CONTINUE;END IF;
  IF NOT pg_try_advisory_xact_lock(hashtextextended('PROVISIONING|'||candidate.event_id,0)) THEN CONTINUE;END IF;
  token:=billing.claim_provisioning_event(candidate.event_id);
  IF token IS NOT NULL THEN
   INSERT INTO platform.tenant_work_claims VALUES(candidate.event_id,token,p_worker);
   RETURN QUERY SELECT candidate.event_id,token;RETURN;
  END IF;
 END LOOP;
END;$$;
CREATE FUNCTION billing.read_tenant_activation_receipt(p_event uuid,p_token uuid) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE answer text;suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR session_user NOT IN ('hich_issuer_'||suffix,'hich_provisioner_'||suffix) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Receipt reader rejected';END IF;
 SELECT result INTO answer FROM billing.tenant_activation_receipts WHERE event_id=p_event AND claim_token=p_token;
 RETURN answer;
END;$$;
CREATE FUNCTION billing.retry_tenant_work(p_event uuid,p_token uuid,p_worker uuid) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
BEGIN
 PERFORM platform.provisioning_identity('provisioner');
 IF NOT EXISTS(SELECT FROM platform.tenant_work_claims c JOIN platform.tenant_workers w ON w.id=c.worker
 JOIN pg_stat_activity b ON b.pid=w.backend_pid AND b.backend_start=w.backend_start
 WHERE c.event_id=p_event AND c.claim_token=p_token AND w.id=p_worker AND b.pid=pg_backend_pid() AND b.usename=session_user) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Retry assignment rejected';END IF;
 RETURN billing.acknowledge_provisioning_readiness(p_event,p_token,false,gen_random_uuid());
END;$$;
CREATE FUNCTION billing.finalize_tenant_activation(p_attempt uuid) RETURNS text
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE a platform.tenant_provisioning_attempts%ROWTYPE;period billing.subscription_periods%ROWTYPE;
 host text;answer text;authorized boolean;receipt billing.tenant_activation_receipts%ROWTYPE;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO receipt FROM billing.tenant_activation_receipts WHERE attempt_id=p_attempt;
 IF FOUND THEN RETURN receipt.result;END IF;
 SELECT * INTO STRICT a FROM platform.tenant_provisioning_attempts WHERE id=p_attempt;
 PERFORM billing.lock_tenant_activation_authority(a.event_id,a.claim_token);
 PERFORM FROM platform.tenant_registry WHERE company_id=a.company_id AND state='BASE_READY' FOR UPDATE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Tenant foundation is not ready';END IF;
 PERFORM FROM platform.tenant_product_resources WHERE company_id=a.company_id AND product_code=a.product_code
 AND state='MIGRATED' AND manifest_digest=a.manifest_digest AND manifest_version=2 FOR UPDATE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Tenant resources are not migrated';END IF;
 SELECT * INTO STRICT a FROM platform.tenant_provisioning_attempts WHERE id=p_attempt FOR UPDATE NOWAIT;
 IF a.state<>'MIGRATED' OR a.lease_until<clock_timestamp()+interval '20 seconds' THEN
  RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Activation generation is stale';END IF;
 SELECT c.hostname INTO STRICT host FROM platform.auth_companies c WHERE c.id=a.company_id;
 PERFORM FROM platform.tenant_host_reservations WHERE company_id=a.company_id AND hostname=host AND state<>'HELD' FOR UPDATE NOWAIT;
 IF NOT FOUND OR NOT EXISTS(SELECT FROM platform.tenant_ingress_attestations i WHERE i.company_id=a.company_id
 AND i.hostname=host AND i.verified_until>clock_timestamp() AND i.verified_by<>session_user) THEN
  RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Protected ingress verification is missing';END IF;
 -- Reconcile again inside the finalization transaction; no Java readiness assertion is trusted.
 IF provisioning_security.inspect_tenant_attempt(a.id)<>'MIGRATED' THEN
  RETURN 'QUARANTINED';END IF;
 SELECT sp.* INTO STRICT period FROM billing.subscription_periods sp JOIN billing.provisioning_outbox e ON e.subscription_id=sp.subscription_id
 WHERE e.id=a.event_id AND sp.state='PENDING_READINESS';
 SELECT EXISTS(SELECT FROM billing.orders o JOIN platform.accounts ac ON ac.id=o.account_id
 JOIN platform.company_memberships m ON m.account_id=ac.id AND m.company_id=a.company_id
 WHERE o.id=period.order_id AND ac.status='ACTIVE' AND ac.email_verified AND m.membership_status='ACTIVE') INTO authorized;
 UPDATE platform.tenant_host_reservations SET state='VERIFIED_PORTAL' WHERE company_id=a.company_id AND state='RESERVED';
 IF authorized THEN
  IF NOT billing.provisioning_eligibility(a.event_id,a.claim_token) THEN
   RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Current activation eligibility rejected';END IF;
  PERFORM provisioning_security.activate_tenant_attempt(a.id);
  UPDATE platform.tenant_host_reservations SET state='ERP_PUBLISHED' WHERE company_id=a.company_id AND state='VERIFIED_PORTAL';
  UPDATE platform.tenant_product_resources SET state='READY' WHERE company_id=a.company_id AND product_code=a.product_code;
 END IF;
 INSERT INTO billing.provisioning_readiness_evidence(event_id,subscription_id,company_id,product_id,generation,claim_token,
 resource_digest,migration_digest,state,correlation_id)
 VALUES(a.event_id,period.subscription_id,a.company_id,period.product_id,a.generation,a.claim_token,a.manifest_digest,a.manifest_digest,'READY',a.correlation_id);
 UPDATE billing.provisioning_outbox SET readiness_generation=a.generation WHERE id=a.event_id;
 PERFORM billing.acknowledge_provisioning_readiness(a.event_id,a.claim_token,true,a.correlation_id);
 SELECT * INTO STRICT period FROM billing.subscription_periods WHERE id=period.id;
 answer:=CASE WHEN period.state='ALLOCATED' THEN 'COMPLETED' ELSE 'REVIEW' END;
 IF (answer='COMPLETED') IS DISTINCT FROM authorized THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Activation authority changed';END IF;
 INSERT INTO billing.tenant_activation_receipts(event_id,claim_token,attempt_id,company_id,product_code,generation,result,period_id,
 valid_from,valid_until,hostname,route,manifest_digest)
 VALUES(a.event_id,a.claim_token,a.id,a.company_id,a.product_code,a.generation,answer,period.id,period.valid_from,period.valid_until,
 host,'/api/v1/erp/'||a.product_code,a.manifest_digest);
 UPDATE platform.tenant_provisioning_attempts SET state=answer WHERE id=a.id;
 INSERT INTO platform.tenant_provisioning_audit(attempt_id,event_id,company_id,generation,manifest_digest,service_identity,action,correlation_id)
 VALUES(a.id,a.event_id,a.company_id,a.generation,a.manifest_digest,session_user,answer,a.correlation_id);
 IF a.lease_until<=clock_timestamp() THEN RAISE EXCEPTION USING ERRCODE='BL001',MESSAGE='Activation deadline expired';END IF;
 RETURN answer;
END;$$;
REVOKE ALL ON FUNCTION billing.guard_tenant_receipt(),billing.lock_tenant_activation_authority(uuid,uuid),
 billing.claim_tenant_work(uuid),billing.read_tenant_activation_receipt(uuid,uuid),billing.retry_tenant_work(uuid,uuid,uuid),
 billing.finalize_tenant_activation(uuid) FROM PUBLIC,hich_runtime;
