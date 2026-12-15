-- Approved Phase 07 capacity adjustment: preserve physical, queue and deadline limits.
CREATE OR REPLACE FUNCTION platform.reserve_tenant_pool(p_company uuid,p_generation bigint,p_instance uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE result uuid;runtime_login text;other_generations integer;
BEGIN
    IF p_company IS NULL OR p_generation IS NULL OR p_generation<=0 THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid tenant generation';
    END IF;
    PERFORM FROM platform.tenant_budget_guard WHERE singleton FOR UPDATE NOWAIT;
    IF NOT EXISTS(SELECT FROM platform.tenant_budget_instance WHERE id=p_instance) THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Deployment admission unavailable';
    END IF;
    runtime_login:='hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't' END
        ||'_r_'||replace(p_company::text,'-','')||'_g'||p_generation::text;
    IF runtime_login IS NULL OR octet_length(runtime_login)>63 OR NOT EXISTS(
        SELECT FROM pg_roles WHERE rolname=runtime_login AND rolcanlogin
        AND NOT rolsuper AND NOT rolcreatedb AND NOT rolcreaterole AND NOT rolreplication
        AND NOT rolbypassrls AND NOT rolinherit AND rolconnlimit BETWEEN 1 AND 2
        AND NOT EXISTS(SELECT FROM pg_auth_members WHERE member=pg_roles.oid)) THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant runtime identity unavailable';
    END IF;
    SELECT token INTO result FROM platform.tenant_pool_generation
       WHERE instance=p_instance AND company=p_company AND generation=p_generation;
    IF FOUND THEN RETURN result; END IF;
    IF NOT EXISTS(SELECT FROM platform.tenant_pool_generation WHERE company=p_company AND generation=p_generation) THEN
        SELECT count(DISTINCT generation) INTO other_generations FROM platform.tenant_pool_generation WHERE company=p_company;
        IF other_generations>=2 OR (SELECT count(*) FROM (SELECT DISTINCT company,generation FROM platform.tenant_pool_generation) g)>=25 THEN
            RAISE EXCEPTION USING ERRCODE='53300',MESSAGE='Tenant generation capacity exhausted';
        END IF;
    END IF;
    INSERT INTO platform.tenant_pool_generation(instance,company,generation,login)
      VALUES(p_instance,p_company,p_generation,runtime_login) RETURNING token INTO result;
    RETURN result;
END;$$;
