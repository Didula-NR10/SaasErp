-- Reclaim finished/abandoned server contexts without relaxing their 1,024-row per-company cap.
-- PostgreSQL row locking orders deletion after any in-flight bind/commit; no data authority is granted.
CREATE FUNCTION platform.release_tenant_operation_context(p_token uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR session_user<>'hich_runtime_'||suffix OR p_token IS NULL THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant context cleanup rejected';END IF;
 DELETE FROM platform.tenant_operation_contexts WHERE token=p_token;
END;$$;
REVOKE ALL ON FUNCTION platform.release_tenant_operation_context(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.release_tenant_operation_context(uuid) TO hich_runtime;
