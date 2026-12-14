-- Preserve UUID readiness generations and bind them to the protected execution attempt.
CREATE OR REPLACE FUNCTION billing.finalize_tenant_activation(p_attempt uuid) RETURNS text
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
 VALUES(a.event_id,period.subscription_id,a.company_id,period.product_id,a.id,a.claim_token,a.manifest_digest,a.manifest_digest,'READY',a.correlation_id);
 UPDATE billing.provisioning_outbox SET readiness_generation=a.id WHERE id=a.event_id;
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
