-- Included only within the administrator bootstrap transaction, not central Flyway.
CREATE FUNCTION provisioning_security.tenant_role_name(p_company uuid, p_kind text, p_generation bigint)
RETURNS name LANGUAGE plpgsql STABLE SECURITY INVOKER
SET search_path = pg_catalog, pg_temp AS $name$
DECLARE environment text; kind text; result text;
BEGIN
    IF p_company IS NULL OR p_generation IS NULL OR p_generation <= 0 THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Invalid tenant identity generation';
    END IF;
    environment := CASE current_database() WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't' END;
    kind := CASE p_kind WHEN 'owner' THEN 'o' WHEN 'runtime' THEN 'r' WHEN 'migration' THEN 'm' END;
    IF environment IS NULL OR kind IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Invalid tenant authority kind or database';
    END IF;
    result := 'hich_' || environment || '_' || kind || '_' || replace(p_company::text, '-', '')
        || CASE WHEN kind = 'o' THEN '' ELSE '_g' || p_generation::text END;
    IF octet_length(result) > 63 OR result !~ '^[a-z][a-z0-9_]*$' THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Invalid generated tenant role identifier';
    END IF;
    RETURN result::name;
END;
$name$;
REVOKE ALL ON FUNCTION provisioning_security.tenant_role_name(uuid, text, bigint) FROM PUBLIC;

CREATE FUNCTION provisioning_security.prepare_tenant_authority(p_job uuid)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
SET createrole_self_grant = '' AS $prepare$
DECLARE
    request provisioning_security.authority_requests%ROWTYPE;
    tenant_schema text;
    owner_role name;
    runtime_role name;
    migration_role name;
    role_name name;
    expected_owner text;
    expected_issuer text;
    operation_limit interval;
BEGIN
    expected_owner := CASE current_database()
        WHEN 'hich_erp' THEN 'hich_security_owner_dev'
        WHEN 'hich_erp_test' THEN 'hich_security_owner_test' END;
    expected_issuer := CASE current_database()
        WHEN 'hich_erp' THEN 'hich_issuer_dev'
        WHEN 'hich_erp_test' THEN 'hich_issuer_test' END;
    IF expected_owner IS NULL OR current_user <> expected_owner OR session_user <> expected_issuer
       OR p_job IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = '42501', MESSAGE = 'Tenant authority issuer identity rejected';
    END IF;
    IF NOT EXISTS (SELECT FROM pg_catalog.pg_namespace n
            JOIN pg_catalog.pg_roles r ON r.oid = n.nspowner
            WHERE n.nspname = 'provisioning_security'
              AND r.rolname = replace(expected_owner, 'owner', 'migrator')
              AND NOT r.rolcanlogin AND NOT r.rolsuper AND NOT r.rolcreaterole)
       OR NOT EXISTS (SELECT FROM pg_catalog.pg_class c
            JOIN pg_catalog.pg_roles r ON r.oid = c.relowner
            WHERE c.oid = 'provisioning_security.authority_requests'::regclass
              AND r.rolname = replace(expected_owner, 'owner', 'migrator'))
       OR EXISTS (SELECT FROM pg_catalog.pg_auth_members
            WHERE roleid IN (SELECT oid FROM pg_catalog.pg_roles WHERE rolname IN
                (expected_owner, expected_issuer, replace(expected_owner, 'owner', 'migrator'))))
       OR EXISTS (SELECT FROM pg_catalog.pg_auth_members
               WHERE member = (SELECT oid FROM pg_catalog.pg_roles WHERE rolname = expected_issuer))
       OR NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = current_user
           AND NOT rolcanlogin AND NOT rolinherit AND rolcreaterole
           AND NOT rolsuper AND NOT rolcreatedb AND NOT rolreplication AND NOT rolbypassrls)
    THEN
        RAISE EXCEPTION USING ERRCODE = '42501', MESSAGE = 'Tenant authority administrative boundary rejected';
    END IF;
    -- Immediate rejection rather than waiting on another request executor.
    SELECT * INTO request FROM provisioning_security.authority_requests
        WHERE job_id = p_job FOR UPDATE NOWAIT;
    operation_limit := current_setting('statement_timeout')::interval;
    IF NOT FOUND OR request.state <> 'PREPARED'
       OR request.expires_at <= clock_timestamp()
       OR request.expires_at > statement_timestamp() + interval '45 seconds'
       OR operation_limit <= interval '0 seconds'
       OR operation_limit > request.expires_at - statement_timestamp()
    THEN
        RAISE EXCEPTION USING ERRCODE = '55000', MESSAGE = 'Tenant authority request or whole-statement deadline rejected';
    END IF;
    IF NOT pg_catalog.pg_try_advisory_xact_lock(pg_catalog.hashtextextended('TENANT_AUTHORITY|' || request.company_id::text, 0)) THEN
        RAISE EXCEPTION USING ERRCODE = '55P03', MESSAGE = 'Tenant authority execution already active';
    END IF;
    tenant_schema := 'tenant_' || replace(request.company_id::text, '-', '');
    owner_role := provisioning_security.tenant_role_name(request.company_id, 'owner', request.generation);
    runtime_role := provisioning_security.tenant_role_name(request.company_id, 'runtime', request.generation);
    migration_role := provisioning_security.tenant_role_name(request.company_id, 'migration', request.generation);
    IF EXISTS (SELECT FROM pg_catalog.pg_namespace WHERE nspname = tenant_schema)
       OR EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname IN (owner_role, runtime_role, migration_role)) THEN
        RAISE EXCEPTION USING ERRCODE = '55000', MESSAGE = 'Tenant authority refuses pre-existing objects';
    END IF;
    FOREACH role_name IN ARRAY ARRAY[owner_role, runtime_role, migration_role] LOOP
        EXECUTE pg_catalog.format('CREATE ROLE %I NOLOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD NULL', role_name);
        -- PostgreSQL 17 automatically grants the non-superuser creator ADMIN.
        -- The bootstrap-superuser grant is immutable to this creator and has
        -- ADMIN TRUE, INHERIT FALSE, SET FALSE. Do not try to rewrite it.
    END LOOP;
    EXECUTE pg_catalog.format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT TRUE, SET TRUE', owner_role, current_user);
    EXECUTE pg_catalog.format('CREATE SCHEMA %I AUTHORIZATION %I', tenant_schema, owner_role);
    EXECUTE pg_catalog.format('REVOKE ALL ON SCHEMA %I FROM PUBLIC', tenant_schema);
    EXECUTE pg_catalog.format('GRANT USAGE ON SCHEMA %I TO %I', tenant_schema, runtime_role);
    -- Serialize database-wide ACL updates; PostgreSQL stores CONNECT grants on one pg_database row.
    PERFORM pg_catalog.pg_advisory_xact_lock(
        pg_catalog.hashtextextended('TENANT_DATABASE_ACL|' || current_database(), 0));
    EXECUTE pg_catalog.format('GRANT CONNECT ON DATABASE %I TO %I, %I', current_database(), runtime_role, migration_role);
    EXECUTE pg_catalog.format('GRANT %I TO %I WITH ADMIN FALSE, INHERIT FALSE, SET TRUE', owner_role, migration_role);
    FOREACH role_name IN ARRAY ARRAY['TABLES', 'SEQUENCES', 'FUNCTIONS', 'TYPES'] LOOP
        -- Keywords come only from this fixed manifest; identifiers use %I.
        EXECUTE pg_catalog.format('ALTER DEFAULT PRIVILEGES FOR ROLE %I REVOKE ALL ON %s FROM PUBLIC', owner_role, role_name);
        EXECUTE pg_catalog.format('ALTER DEFAULT PRIVILEGES FOR ROLE %I IN SCHEMA %I REVOKE ALL ON %s FROM PUBLIC', owner_role, tenant_schema, role_name);
    END LOOP;
    -- PostgreSQL checks inherited ownership for GRANT/default ACL operations.
    -- Remove our transient grant only; the bootstrap-superuser ADMIN grant stays.
    EXECUTE pg_catalog.format('REVOKE %I FROM %I GRANTED BY %I', owner_role, current_user, current_user);
    IF EXISTS (
        SELECT FROM pg_catalog.pg_auth_members membership
        JOIN pg_catalog.pg_roles granted ON granted.oid = membership.roleid
        JOIN pg_catalog.pg_roles member_role ON member_role.oid = membership.member
        WHERE (granted.rolname IN (owner_role, runtime_role, migration_role)
            OR member_role.rolname IN (owner_role, runtime_role, migration_role))
        AND NOT (
            (member_role.rolname = current_user AND granted.rolname IN (owner_role, runtime_role, migration_role)
                AND NOT membership.inherit_option
                AND membership.admin_option AND NOT membership.set_option AND membership.grantor = 10)
            OR (member_role.rolname = migration_role AND granted.rolname = owner_role
                AND NOT membership.admin_option AND NOT membership.inherit_option AND membership.set_option
                AND membership.grantor = (SELECT oid FROM pg_catalog.pg_roles WHERE rolname = current_user))
        )
    ) OR EXISTS (
        SELECT FROM pg_catalog.pg_database database
        CROSS JOIN (VALUES (runtime_role), (migration_role)) AS restricted(role_name)
        CROSS JOIN (VALUES ('CONNECT'), ('CREATE'), ('TEMP')) AS privilege(name)
        WHERE database.datallowconn
          AND (database.datname <> current_database() OR privilege.name <> 'CONNECT')
          AND pg_catalog.has_database_privilege(restricted.role_name::text, database.oid, privilege.name)
    ) OR pg_catalog.has_schema_privilege(runtime_role::text, tenant_schema, 'CREATE')
      OR pg_catalog.has_schema_privilege(runtime_role::text, 'platform', 'USAGE')
      OR pg_catalog.has_schema_privilege(runtime_role::text, 'billing', 'USAGE')
      OR pg_catalog.has_schema_privilege(runtime_role::text, 'provisioning_security', 'USAGE')
    THEN
        RAISE EXCEPTION USING ERRCODE = '42501', MESSAGE = 'Tenant authority effective privileges rejected';
    END IF;
    IF clock_timestamp() >= request.expires_at THEN
        RAISE EXCEPTION USING ERRCODE = '55000', MESSAGE = 'Tenant authority deadline expired';
    END IF;
    UPDATE provisioning_security.authority_requests SET state = 'CLOSED' WHERE job_id = p_job;
END;
$prepare$;
REVOKE ALL ON FUNCTION provisioning_security.prepare_tenant_authority(uuid) FROM PUBLIC;

DO $function_owners$
DECLARE suffix text := CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN
    EXECUTE pg_catalog.format('GRANT CREATE ON SCHEMA provisioning_security TO %I', 'hich_security_owner_' || suffix);
    EXECUTE pg_catalog.format('ALTER FUNCTION provisioning_security.tenant_role_name(uuid, text, bigint) OWNER TO %I', 'hich_security_owner_' || suffix);
    EXECUTE pg_catalog.format('ALTER FUNCTION provisioning_security.prepare_tenant_authority(uuid) OWNER TO %I', 'hich_security_owner_' || suffix);
    EXECUTE pg_catalog.format('REVOKE CREATE ON SCHEMA provisioning_security FROM %I', 'hich_security_owner_' || suffix);
    EXECUTE pg_catalog.format('GRANT EXECUTE ON FUNCTION provisioning_security.prepare_tenant_authority(uuid) TO %I', 'hich_issuer_' || suffix);
END;
$function_owners$;

DO $installed_contract$
DECLARE
    expected_owner text := CASE current_database() WHEN 'hich_erp' THEN 'hich_security_owner_dev' ELSE 'hich_security_owner_test' END;
    expected_issuer text := CASE current_database() WHEN 'hich_erp' THEN 'hich_issuer_dev' ELSE 'hich_issuer_test' END;
BEGIN
    -- Reject ambient administrator default grants as well as PUBLIC defaults.
    IF EXISTS (
        SELECT FROM pg_catalog.pg_proc routine
        JOIN pg_catalog.pg_namespace namespace ON namespace.oid = routine.pronamespace
        CROSS JOIN LATERAL pg_catalog.aclexplode(COALESCE(routine.proacl, pg_catalog.acldefault('f', routine.proowner))) privilege
        WHERE namespace.nspname = 'provisioning_security'
          AND (routine.proowner <> (SELECT oid FROM pg_catalog.pg_roles WHERE rolname = expected_owner)
            OR privilege.grantee NOT IN (
                (SELECT oid FROM pg_catalog.pg_roles WHERE rolname = expected_owner),
                CASE WHEN routine.proname = 'prepare_tenant_authority'
                    THEN (SELECT oid FROM pg_catalog.pg_roles WHERE rolname = expected_issuer)
                    ELSE (SELECT oid FROM pg_catalog.pg_roles WHERE rolname = expected_owner) END))
    ) OR EXISTS (
        SELECT FROM pg_catalog.pg_class relation
        JOIN pg_catalog.pg_namespace namespace ON namespace.oid = relation.relnamespace
        CROSS JOIN LATERAL pg_catalog.aclexplode(COALESCE(relation.relacl, pg_catalog.acldefault('r', relation.relowner))) privilege
        WHERE namespace.nspname = 'provisioning_security' AND relation.relkind = 'r'
          AND privilege.grantee NOT IN (relation.relowner,
                (SELECT oid FROM pg_catalog.pg_roles WHERE rolname = expected_owner))
    ) THEN
        RAISE EXCEPTION 'Unexpected private capability owner or execution/data grant';
    END IF;
END;
$installed_contract$;
