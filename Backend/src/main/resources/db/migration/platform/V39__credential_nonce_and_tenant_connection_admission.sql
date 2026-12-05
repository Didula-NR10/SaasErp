-- Non-secret metadata only. Keys/plaintext/password verifiers never enter these tables.
CREATE TABLE platform.tenant_credential_nonce (
    purpose text NOT NULL CHECK (purpose IN ('RUNTIME','MIGRATION')),
    key_version text NOT NULL CHECK (key_version ~ '^[a-zA-Z0-9_-]{1,64}$'),
    counter bigint NOT NULL DEFAULT 0 CHECK (counter >= 0),
    PRIMARY KEY (purpose,key_version)
);
CREATE TABLE platform.tenant_budget_guard (singleton boolean PRIMARY KEY CHECK(singleton));
INSERT INTO platform.tenant_budget_guard VALUES(true);
CREATE TABLE platform.tenant_budget_instance (
    id uuid PRIMARY KEY,
    central_limit integer NOT NULL CHECK(central_limit BETWEEN 0 AND 8),
    worker_limit integer NOT NULL CHECK(worker_limit BETWEEN 0 AND 4),
    control_limit integer NOT NULL CHECK(control_limit BETWEEN 1 AND 2)
);
CREATE TABLE platform.tenant_pool_generation (
    token uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    instance uuid NOT NULL REFERENCES platform.tenant_budget_instance(id),
    company uuid NOT NULL,
    generation bigint NOT NULL CHECK(generation>0),
    login name NOT NULL,
    UNIQUE(instance,company,generation)
);
CREATE TABLE platform.tenant_pool_physical (
    token uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    pool uuid NOT NULL REFERENCES platform.tenant_pool_generation(token),
    backend_pid integer
);
CREATE TABLE platform.tenant_pool_queue (
    token uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    instance uuid NOT NULL REFERENCES platform.tenant_budget_instance(id)
);
REVOKE ALL ON platform.tenant_credential_nonce,platform.tenant_budget_guard,
    platform.tenant_budget_instance,platform.tenant_pool_generation,
    platform.tenant_pool_physical,platform.tenant_pool_queue FROM PUBLIC,hich_runtime;

CREATE FUNCTION platform.reserve_credential_nonce(p_purpose text,p_version text)
RETURNS bytea LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE n bigint;
BEGIN
    IF p_purpose IS NULL OR p_purpose NOT IN ('RUNTIME','MIGRATION')
       OR p_version IS NULL OR p_version !~ '^[a-zA-Z0-9_-]{1,64}$'
       OR (p_purpose='MIGRATION' AND session_user NOT IN ('hich_migrator_dev','hich_migrator_test')) THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Credential nonce authority rejected';
    END IF;
    -- Privileged registration is required. Never INSERT/reset a missing key counter here.
    UPDATE platform.tenant_credential_nonce SET counter=counter+1
       WHERE purpose=p_purpose AND key_version=p_version AND counter<9223372036854775807
       RETURNING counter INTO n;
    IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Credential nonce unavailable'; END IF;
    RETURN decode('00000000'||lpad(to_hex(n),16,'0'),'hex');
END;$$;
REVOKE ALL ON FUNCTION platform.reserve_credential_nonce(text,text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.reserve_credential_nonce(text,text) TO hich_runtime;

CREATE FUNCTION platform.register_tenant_budget(p_instance uuid,p_central integer,p_workers integer,p_control integer)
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
    IF capacity-reserved<50 OR central_used+p_central>8 OR worker_used+p_workers>4 OR control_used+p_control>2 THEN
        RAISE EXCEPTION USING ERRCODE='53300',MESSAGE='Deployment connection capacity rejected';
    END IF;
    -- No upsert: a restarted process cannot reuse an old live/crashed claim.
    INSERT INTO platform.tenant_budget_instance VALUES(p_instance,p_central,p_workers,p_control);
END;$$;
REVOKE ALL ON FUNCTION platform.register_tenant_budget(uuid,integer,integer,integer) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.register_tenant_budget(uuid,integer,integer,integer) TO hich_runtime;

CREATE FUNCTION platform.enter_tenant_pool_queue(p_instance uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE result uuid;
BEGIN
    PERFORM FROM platform.tenant_budget_guard WHERE singleton FOR UPDATE NOWAIT;
    IF NOT EXISTS(SELECT FROM platform.tenant_budget_instance WHERE id=p_instance)
       OR (SELECT count(*) FROM platform.tenant_pool_queue)>=64 THEN
        RAISE EXCEPTION USING ERRCODE='53300',MESSAGE='Tenant acquisition queue full';
    END IF;
    INSERT INTO platform.tenant_pool_queue(instance) VALUES(p_instance) RETURNING token INTO result;
    RETURN result;
END;$$;
CREATE FUNCTION platform.leave_tenant_pool_queue(p_token uuid,p_instance uuid)
RETURNS void LANGUAGE sql SECURITY DEFINER SET search_path=pg_catalog AS $$
    DELETE FROM platform.tenant_pool_queue WHERE token=p_token AND instance=p_instance;
$$;
REVOKE ALL ON FUNCTION platform.enter_tenant_pool_queue(uuid),platform.leave_tenant_pool_queue(uuid,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.enter_tenant_pool_queue(uuid),platform.leave_tenant_pool_queue(uuid,uuid) TO hich_runtime;

CREATE FUNCTION platform.reserve_tenant_pool(p_company uuid,p_generation bigint,p_instance uuid)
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
        IF other_generations>=2 OR (SELECT count(*) FROM (SELECT DISTINCT company,generation FROM platform.tenant_pool_generation) g)>=12 THEN
            RAISE EXCEPTION USING ERRCODE='53300',MESSAGE='Tenant generation capacity exhausted';
        END IF;
    END IF;
    INSERT INTO platform.tenant_pool_generation(instance,company,generation,login)
      VALUES(p_instance,p_company,p_generation,runtime_login) RETURNING token INTO result;
    RETURN result;
END;$$;
REVOKE ALL ON FUNCTION platform.reserve_tenant_pool(uuid,bigint,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.reserve_tenant_pool(uuid,bigint,uuid) TO hich_runtime;

CREATE FUNCTION platform.reserve_tenant_physical(p_pool uuid,p_instance uuid)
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
    IF (SELECT count(*) FROM platform.tenant_pool_physical)>=24 OR
       (SELECT count(*) FROM platform.tenant_pool_physical p JOIN platform.tenant_pool_generation g ON g.token=p.pool WHERE g.company=company_id)>=2 THEN
        RAISE EXCEPTION USING ERRCODE='53300',MESSAGE='Tenant physical connection capacity exhausted';
    END IF;
    INSERT INTO platform.tenant_pool_physical(pool) VALUES(p_pool) RETURNING token INTO result;
    RETURN result;
END;$$;
REVOKE ALL ON FUNCTION platform.reserve_tenant_physical(uuid,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.reserve_tenant_physical(uuid,uuid) TO hich_runtime;

CREATE FUNCTION tenant_admission.bind_runtime_connection(p_token uuid)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE expected_login name;bound_pid integer;
BEGIN
    SELECT g.login,p.backend_pid INTO expected_login,bound_pid FROM platform.tenant_pool_physical p
      JOIN platform.tenant_pool_generation g ON g.token=p.pool WHERE p.token=p_token FOR UPDATE OF p NOWAIT;
    IF NOT FOUND OR expected_login<>session_user OR (bound_pid IS NOT NULL AND bound_pid<>pg_backend_pid()) THEN
        RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Physical tenant connection binding rejected';
    END IF;
    UPDATE platform.tenant_pool_physical SET backend_pid=pg_backend_pid() WHERE token=p_token;
END;$$;
REVOKE ALL ON FUNCTION tenant_admission.bind_runtime_connection(uuid) FROM PUBLIC;

CREATE FUNCTION platform.release_tenant_physical(p_token uuid,p_instance uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
DECLARE expected_login name;bound_pid integer;
BEGIN
    PERFORM FROM platform.tenant_budget_guard WHERE singleton FOR UPDATE NOWAIT;
    SELECT g.login,p.backend_pid INTO expected_login,bound_pid FROM platform.tenant_pool_physical p
      JOIN platform.tenant_pool_generation g ON g.token=p.pool WHERE p.token=p_token AND g.instance=p_instance FOR UPDATE OF p;
    IF NOT FOUND THEN RETURN true; END IF;
    IF (bound_pid IS NOT NULL AND EXISTS(SELECT FROM pg_stat_activity WHERE pid=bound_pid))
       OR bound_pid IS NULL THEN RETURN false; END IF; -- Unbound/ambiguous connection attempts retain capacity.
    DELETE FROM platform.tenant_pool_physical WHERE token=p_token;
    RETURN true;
END;$$;
CREATE FUNCTION platform.release_tenant_pool(p_pool uuid,p_instance uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog AS $$
BEGIN
    PERFORM FROM platform.tenant_budget_guard WHERE singleton FOR UPDATE NOWAIT;
    IF EXISTS(SELECT FROM platform.tenant_pool_physical WHERE pool=p_pool) THEN RETURN false; END IF;
    DELETE FROM platform.tenant_pool_generation WHERE token=p_pool AND instance=p_instance;
    RETURN true;
END;$$;
REVOKE ALL ON FUNCTION platform.release_tenant_physical(uuid,uuid),platform.release_tenant_pool(uuid,uuid) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.release_tenant_physical(uuid,uuid),platform.release_tenant_pool(uuid,uuid) TO hich_runtime;

-- Runtime envelopes only. Migration envelopes stay behind the private issuer boundary.
CREATE TABLE platform.tenant_runtime_credentials (
    company uuid NOT NULL,
    generation bigint NOT NULL CHECK(generation>0),
    expires_at timestamptz NOT NULL,
    key_version text NOT NULL CHECK(key_version ~ '^[a-zA-Z0-9_-]{1,64}$'),
    nonce bytea NOT NULL CHECK(octet_length(nonce)=12),
    ciphertext bytea NOT NULL CHECK(octet_length(ciphertext) BETWEEN 16 AND 1040),
    state text NOT NULL CHECK(state IN ('STAGED','ACTIVE','DRAINING','REVOKING','REVOKED')),
    PRIMARY KEY(company,generation)
);
CREATE UNIQUE INDEX tenant_runtime_one_active ON platform.tenant_runtime_credentials(company) WHERE state='ACTIVE';
CREATE UNIQUE INDEX tenant_runtime_one_draining ON platform.tenant_runtime_credentials(company) WHERE state='DRAINING';
REVOKE ALL ON platform.tenant_runtime_credentials FROM PUBLIC,hich_runtime;
CREATE FUNCTION platform.load_tenant_runtime_credential(p_company uuid,p_generation bigint DEFAULT NULL)
RETURNS TABLE(generation bigint,expires_at timestamptz,key_version text,nonce bytea,ciphertext bytea,state text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog AS $$
    SELECT c.generation,c.expires_at,c.key_version,c.nonce,c.ciphertext,c.state
      FROM platform.tenant_runtime_credentials c WHERE c.company=p_company AND c.expires_at>statement_timestamp()
      AND ((p_generation IS NULL AND c.state='ACTIVE') OR (p_generation=c.generation AND c.state IN ('ACTIVE','DRAINING')));
$$;
REVOKE ALL ON FUNCTION platform.load_tenant_runtime_credential(uuid,bigint) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.load_tenant_runtime_credential(uuid,bigint) TO hich_runtime;
