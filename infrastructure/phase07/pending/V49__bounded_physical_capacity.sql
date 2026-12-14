-- STAGED: outside Flyway; activate only after the source-bound memory gate passes.
CREATE OR REPLACE FUNCTION platform.register_tenant_budget(p_instance uuid,p_central integer,p_workers integer,p_control integer)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE central_used integer;worker_used integer;control_used integer;capacity integer;reserved integer;
BEGIN
    IF p_instance IS NULL OR p_central IS NULL OR p_workers IS NULL OR p_control IS NULL
       OR p_central NOT BETWEEN 0 AND 8 OR p_workers NOT BETWEEN 0 AND 4 OR p_control NOT BETWEEN 1 AND 2 THEN
        RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Invalid deployment connection budget';
    END IF;
    PERFORM FROM platform.tenant_budget_guard WHERE singleton FOR UPDATE NOWAIT;
    SELECT COALESCE(sum(central_limit),0),COALESCE(sum(worker_limit),0),COALESCE(sum(control_limit),0)
        INTO central_used,worker_used,control_used FROM platform.tenant_budget_instance;
    capacity:=current_setting('max_connections')::integer;
    reserved:=current_setting('superuser_reserved_connections')::integer+current_setting('reserved_connections')::integer;
    IF capacity-reserved<83 OR central_used+p_central>8 OR worker_used+p_workers>4 OR control_used+p_control>3 THEN
        RAISE EXCEPTION USING ERRCODE='53300',MESSAGE='Deployment connection capacity rejected';
    END IF;
    -- No upsert: a restarted process cannot reuse an old live/crashed claim.
    INSERT INTO platform.tenant_budget_instance VALUES(p_instance,p_central,p_workers,p_control);
END;$$;
REVOKE ALL ON FUNCTION platform.register_tenant_budget(uuid,integer,integer,integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.register_tenant_budget(uuid,integer,integer,integer) TO hich_runtime;


CREATE OR REPLACE FUNCTION platform.reserve_tenant_physical(p_pool uuid,p_instance uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE company_id uuid;result uuid;
BEGIN
    PERFORM FROM platform.tenant_budget_guard WHERE singleton FOR UPDATE NOWAIT;
    SELECT company INTO company_id FROM platform.tenant_pool_generation WHERE token=p_pool AND instance=p_instance;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant pool reservation unavailable'; END IF;
    -- Only positively confirmed dead sessions can release physical capacity.
    DELETE FROM platform.tenant_pool_physical physical USING platform.tenant_pool_generation generation
      WHERE generation.token=physical.pool AND physical.backend_pid IS NOT NULL
        AND NOT EXISTS(SELECT FROM pg_stat_activity WHERE pid=physical.backend_pid);
    IF (SELECT count(*) FROM platform.tenant_pool_physical)>=56 OR
       (SELECT count(*) FROM platform.tenant_pool_physical p JOIN platform.tenant_pool_generation g ON g.token=p.pool WHERE g.company=company_id)>=8 THEN
        RAISE EXCEPTION USING ERRCODE='53300',MESSAGE='Tenant physical connection capacity exhausted';
    END IF;
    INSERT INTO platform.tenant_pool_physical(pool) VALUES(p_pool) RETURNING token INTO result;
    RETURN result;
END;$$;
REVOKE ALL ON FUNCTION platform.reserve_tenant_physical(uuid,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.reserve_tenant_physical(uuid,uuid) TO hich_runtime;


-- Preserve generation, queue, deadline and authority checks under approved physical ceilings.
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
        AND NOT rolbypassrls AND NOT rolinherit AND rolconnlimit BETWEEN 1 AND 8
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

-- Reclaim demand is non-secret, bounded independently to 64 and never reuses physical capacity.
CREATE TABLE platform.tenant_idle_reclaim_request (
 company uuid PRIMARY KEY,
 pool uuid NOT NULL REFERENCES platform.tenant_pool_generation(token) ON DELETE CASCADE,
 ordinal bigint GENERATED ALWAYS AS IDENTITY UNIQUE,
 expires_at timestamptz NOT NULL
);
ALTER TABLE platform.tenant_pool_generation ADD COLUMN last_idle_reclaim_probe timestamptz NOT NULL DEFAULT '-infinity';
REVOKE ALL ON platform.tenant_idle_reclaim_request FROM PUBLIC,hich_runtime;

CREATE FUNCTION platform.try_reserve_tenant_physical(p_pool uuid,p_instance uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE company_id uuid; first_company uuid; result uuid;
BEGIN
 PERFORM FROM platform.tenant_budget_guard WHERE singleton FOR UPDATE NOWAIT;
 SELECT company INTO company_id FROM platform.tenant_pool_generation WHERE token=p_pool AND instance=p_instance;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant pool reservation unavailable'; END IF;
 -- Only demand expires. Physical reservations still require confirmed backend death.
 DELETE FROM platform.tenant_idle_reclaim_request WHERE expires_at<=clock_timestamp();
 SELECT company INTO first_company FROM platform.tenant_idle_reclaim_request ORDER BY ordinal LIMIT 1;
 IF first_company IS NULL OR first_company=company_id THEN
  BEGIN
   result:=platform.reserve_tenant_physical(p_pool,p_instance);
   DELETE FROM platform.tenant_idle_reclaim_request WHERE company=company_id;
   RETURN result;
  EXCEPTION WHEN SQLSTATE '53300' THEN
   -- Return NULL rather than raise: commit bounded demand so other processes can observe it.
  END;
 END IF;
 IF NOT EXISTS(SELECT FROM platform.tenant_idle_reclaim_request WHERE company=company_id)
   AND (SELECT count(*) FROM platform.tenant_idle_reclaim_request)<64 THEN
  INSERT INTO platform.tenant_idle_reclaim_request(company,pool,expires_at)
   VALUES(company_id,p_pool,clock_timestamp()+interval '2 seconds');
 END IF;
 RETURN NULL;
END;$$;

CREATE FUNCTION platform.next_tenant_idle_reclaim(p_instance uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE requested_pool uuid; victim uuid;
BEGIN
 PERFORM FROM platform.tenant_budget_guard WHERE singleton FOR UPDATE NOWAIT;
 IF NOT EXISTS(SELECT FROM platform.tenant_budget_instance WHERE id=p_instance) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Deployment admission unavailable';
 END IF;
 DELETE FROM platform.tenant_idle_reclaim_request WHERE expires_at<=clock_timestamp();
 SELECT pool INTO requested_pool FROM platform.tenant_idle_reclaim_request ORDER BY ordinal LIMIT 1;
 IF requested_pool IS NULL THEN RETURN NULL; END IF;
 -- Owner must independently exclude checkout and recheck local borrowers/waiters.
 -- Rotate candidates rather than repeatedly selecting one active generation.
 SELECT g.token INTO victim FROM platform.tenant_pool_generation g
 WHERE g.instance=p_instance AND g.token<>requested_pool
  AND EXISTS(SELECT FROM platform.tenant_pool_physical p WHERE p.pool=g.token AND NOT EXISTS(SELECT FROM platform.tenant_idle_physical_claim c WHERE c.physical=p.token))
  AND (SELECT count(*) FROM platform.tenant_pool_physical p
       JOIN platform.tenant_pool_generation other ON other.token=p.pool WHERE other.company=g.company)
      -(SELECT count(*) FROM platform.tenant_idle_physical_claim c JOIN platform.tenant_pool_physical p ON p.token=c.physical JOIN platform.tenant_pool_generation other ON other.token=p.pool WHERE other.company=g.company)>2
 ORDER BY g.last_idle_reclaim_probe,g.token LIMIT 1;
 IF victim IS NOT NULL THEN
  UPDATE platform.tenant_pool_generation SET last_idle_reclaim_probe=clock_timestamp() WHERE token=victim;
 END IF;
 RETURN victim;
END;$$;
REVOKE ALL ON FUNCTION platform.try_reserve_tenant_physical(uuid,uuid),platform.next_tenant_idle_reclaim(uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.try_reserve_tenant_physical(uuid,uuid),platform.next_tenant_idle_reclaim(uuid) TO hich_runtime;
-- Runtime cannot bypass FIFO admission via the old primitive.
REVOKE EXECUTE ON FUNCTION platform.reserve_tenant_physical(uuid,uuid) FROM hich_runtime;

-- Outstanding evictions count against a company's two-slot retained floor.
-- A claim disappears only when its physical reservation is positively released.
CREATE TABLE platform.tenant_idle_physical_claim (
 physical uuid PRIMARY KEY REFERENCES platform.tenant_pool_physical(token) ON DELETE CASCADE
);
REVOKE ALL ON platform.tenant_idle_physical_claim FROM PUBLIC,hich_runtime;

CREATE FUNCTION platform.claim_tenant_idle_physical(p_physical uuid,p_instance uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE physical_id uuid;company_id uuid;pool_id uuid;requested_pool uuid;
BEGIN
 PERFORM FROM platform.tenant_budget_guard WHERE singleton FOR UPDATE NOWAIT;
 SELECT p.token,g.company,g.token INTO physical_id,company_id,pool_id
 FROM platform.tenant_pool_physical p JOIN platform.tenant_pool_generation g ON g.token=p.pool
 WHERE p.token=p_physical AND g.instance=p_instance AND p.backend_pid IS NOT NULL
  AND EXISTS(SELECT FROM pg_stat_activity a WHERE a.pid=p.backend_pid AND a.usename=g.login AND a.datname=current_database());
 IF NOT FOUND OR EXISTS(SELECT FROM platform.tenant_idle_physical_claim WHERE physical=physical_id) THEN RETURN false; END IF;
 SELECT pool INTO requested_pool FROM platform.tenant_idle_reclaim_request
 WHERE expires_at>clock_timestamp() ORDER BY ordinal LIMIT 1;
 IF requested_pool IS NULL OR requested_pool=pool_id THEN RETURN false; END IF;
 IF (SELECT count(*) FROM platform.tenant_pool_physical p JOIN platform.tenant_pool_generation g ON g.token=p.pool WHERE g.company=company_id)
    -(SELECT count(*) FROM platform.tenant_idle_physical_claim c JOIN platform.tenant_pool_physical p ON p.token=c.physical JOIN platform.tenant_pool_generation g ON g.token=p.pool WHERE g.company=company_id)<=2 THEN RETURN false; END IF;
 INSERT INTO platform.tenant_idle_physical_claim VALUES(physical_id);
 RETURN true;
END;$$;
REVOKE ALL ON FUNCTION platform.claim_tenant_idle_physical(uuid,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.claim_tenant_idle_physical(uuid,uuid) TO hich_runtime;
