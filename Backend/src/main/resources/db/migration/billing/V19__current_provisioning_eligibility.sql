-- Phase 07 must recheck this capability immediately before idempotent tenant work.
-- No ordinary runtime grant, network endpoint, tenant DDL or legacy backfill.
CREATE FUNCTION billing.provisioning_eligibility(p_event uuid,p_token uuid) RETURNS boolean
LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
 IF p_event IS NULL OR p_token IS NULL THEN RETURN false; END IF;
 RETURN EXISTS(
  SELECT 1 FROM billing.provisioning_outbox e
  JOIN billing.subscriptions s ON s.id=e.subscription_id
  JOIN platform.auth_companies c ON c.id=s.company_id
  JOIN platform.catalog_products product ON product.id=s.product_id
  JOIN billing.subscription_periods period ON period.subscription_id=s.id
  JOIN billing.orders o ON o.id=period.order_id
  JOIN platform.accounts a ON a.id=o.account_id
  JOIN platform.company_memberships m ON m.account_id=a.id AND m.company_id=c.id
  WHERE e.id=p_event AND e.state='PROCESSING' AND e.lease_token=p_token AND e.lease_until>clock_timestamp()
   AND c.status='ACTIVE' AND product.availability='AVAILABLE' AND product.provisioning_supported
   AND period.state='PENDING_READINESS' AND o.state='PAYMENT_VERIFIED'
   AND a.status='ACTIVE' AND a.email_verified AND m.membership_status='ACTIVE');
END;$$;
REVOKE ALL ON FUNCTION billing.provisioning_eligibility(uuid,uuid) FROM PUBLIC,hich_runtime,hich_runtime_dev,hich_runtime_test;
