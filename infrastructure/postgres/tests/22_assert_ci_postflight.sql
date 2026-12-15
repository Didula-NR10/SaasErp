-- Read-only launch/expansion postflight; never recovers or deletes fixtures.
\set ON_ERROR_STOP on
BEGIN READ ONLY;
SET LOCAL statement_timeout='10s';
SET LOCAL lock_timeout='1s';
SELECT set_config('hich.ci.expected_platform', :'expected_platform', true);
DO $$
DECLARE expected integer:=current_setting('hich.ci.expected_platform')::integer; remaining bigint;
BEGIN
 IF expected NOT IN (48,49) OR current_database() NOT IN ('hich_erp','hich_erp_test')
 OR current_user<>session_user OR session_user<>(CASE current_database() WHEN 'hich_erp' THEN 'hich_migrator_dev' ELSE 'hich_migrator_test' END) THEN
  RAISE EXCEPTION 'Restricted CI postflight identity or scope rejected';
 END IF;
 IF (SELECT max(version::integer) FROM platform.flyway_schema_history WHERE success AND version IS NOT NULL) IS DISTINCT FROM expected
 OR (SELECT max(version::integer) FROM billing.flyway_schema_history WHERE success AND version IS NOT NULL) IS DISTINCT FROM 35
 OR (to_regprocedure('platform.try_reserve_tenant_physical(uuid,uuid)') IS NOT NULL) IS DISTINCT FROM (expected=49) THEN
  RAISE EXCEPTION 'Installed CI policy does not match verification scope';
 END IF;
 -- Native fixture roles must be gone; unrelated historical NOLOGIN identities are retained.
 SELECT
  (SELECT count(*) FROM pg_namespace WHERE nspname ~ '^tenant_0[456]a00000[0-9a-f]{24}$')+
  (SELECT count(*) FROM platform.auth_companies WHERE id::text ~ '^0[456]a00000-' AND hostname='phase07-'||id||'.example.test')+
  (SELECT count(*) FROM platform.tenant_registry WHERE company_id::text ~ '^0[456]a00000-')+
  (SELECT count(*) FROM platform.tenant_product_resources WHERE company_id::text ~ '^0[456]a00000-')+
  (SELECT count(*) FROM platform.tenant_host_reservations WHERE company_id::text ~ '^0[456]a00000-')+
  (SELECT count(*) FROM platform.tenant_provisioning_attempts WHERE company_id::text ~ '^0[456]a00000-')+
  (SELECT count(*) FROM platform.tenant_work_claims claim JOIN billing.provisioning_outbox event ON event.id=claim.event_id JOIN billing.subscriptions subscription ON subscription.id=event.subscription_id WHERE subscription.company_id::text ~ '^0[456]a00000-')+
  (SELECT count(*) FROM platform.company_profiles WHERE business_name='Phase07 native fixture')+
  (SELECT count(*) FROM platform.accounts WHERE normalized_email LIKE 'phase07-owner-%@example.test' OR normalized_email LIKE 'phase07-manager-%@example.test' OR normalized_email LIKE 'phase07-user-%@example.test')+
  (SELECT count(*) FROM platform.tenant_operation_contexts)+
  (SELECT count(*) FROM platform.tenant_pool_generation)+
  (SELECT count(*) FROM platform.tenant_pool_physical)+
  (SELECT count(*) FROM platform.tenant_pool_queue)+
  (SELECT count(*) FROM platform.tenant_budget_instance)+
  (SELECT count(*) FROM pg_roles WHERE rolname ~ '^hich_[dt]_[orm]_0[456]a00000[0-9a-f]{24}(_g[0-9]+)?$')
 INTO remaining;
 IF remaining<>0 THEN RAISE EXCEPTION 'Synthetic fixture or resource reservations remain: %',remaining;END IF;
END;$$;
COMMIT;
