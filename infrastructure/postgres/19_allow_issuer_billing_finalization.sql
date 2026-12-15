-- Additive schema visibility for the two existing issuer-only billing capabilities.
\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout='1s'; SET LOCAL statement_timeout='15s';
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END; issuer name;
BEGIN
 issuer:='hich_issuer_'||suffix;
 IF suffix IS NULL OR current_user<>session_user OR session_user NOT IN ('hich_dev','postgres')
 OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user)
 OR has_schema_privilege(issuer,'billing','USAGE')
 OR (SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
  WHERE n.nspname='billing' AND has_function_privilege(issuer,p.oid,'EXECUTE'))<>2
 OR NOT has_function_privilege(issuer,'billing.finalize_tenant_activation(uuid)','EXECUTE')
 OR NOT has_function_privilege(issuer,'billing.read_tenant_activation_receipt(uuid,uuid)','EXECUTE')
 OR EXISTS(SELECT FROM pg_class cl JOIN pg_namespace n ON n.oid=cl.relnamespace
  WHERE n.nspname='billing' AND cl.relkind IN ('r','p','v','m','S')
  AND (has_table_privilege(issuer,cl.oid,'SELECT') OR has_table_privilege(issuer,cl.oid,'INSERT')
   OR has_table_privilege(issuer,cl.oid,'UPDATE') OR has_table_privilege(issuer,cl.oid,'DELETE')))
 THEN RAISE EXCEPTION 'Issuer billing predecessor authority changed';END IF;
END;$$;
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN EXECUTE format('GRANT USAGE ON SCHEMA billing TO %I','hich_issuer_'||suffix);END;$$;
DO $$ DECLARE issuer name:='hich_issuer_'||(CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END);
BEGIN
 IF NOT has_schema_privilege(issuer,'billing','USAGE') OR has_schema_privilege(issuer,'billing','CREATE')
 OR (SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
  WHERE n.nspname='billing' AND has_function_privilege(issuer,p.oid,'EXECUTE'))<>2
 OR NOT has_function_privilege(issuer,'billing.finalize_tenant_activation(uuid)','EXECUTE')
 OR NOT has_function_privilege(issuer,'billing.read_tenant_activation_receipt(uuid,uuid)','EXECUTE')
 OR EXISTS(SELECT FROM pg_class cl JOIN pg_namespace n ON n.oid=cl.relnamespace
  WHERE n.nspname='billing' AND cl.relkind IN ('r','p','v','m','S')
  AND (has_table_privilege(issuer,cl.oid,'SELECT') OR has_table_privilege(issuer,cl.oid,'INSERT')
   OR has_table_privilege(issuer,cl.oid,'UPDATE') OR has_table_privilege(issuer,cl.oid,'DELETE')))
 THEN RAISE EXCEPTION 'Issuer billing finalization grant expanded unexpectedly';END IF;
END;$$;
COMMIT;
