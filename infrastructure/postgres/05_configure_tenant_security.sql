-- Administrator-only, one-time authority bootstrap after scripts 00–04.
-- No secrets, tenant activation, existing object adoption, or Flyway history edits.
\set ON_ERROR_STOP on
BEGIN;
DO $bootstrap$
DECLARE
    suffix text;
    owner_role text;
    migrator_role text;
    issuer_role text;
    role_name text;
BEGIN
    IF current_database() NOT IN ('hich_erp', 'hich_erp_test')
       OR session_user NOT IN ('hich_dev', 'postgres')
       OR current_user <> session_user
       OR NOT (SELECT rolsuper FROM pg_catalog.pg_roles WHERE rolname = current_user)
       OR current_setting('server_version_num')::integer NOT BETWEEN 170000 AND 179999
    THEN
        RAISE EXCEPTION 'Tenant authority bootstrap requires the designated PostgreSQL 17 administrator';
    END IF;
    suffix := CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
    owner_role := 'hich_security_owner_' || suffix;
    migrator_role := 'hich_security_migrator_' || suffix;
    issuer_role := 'hich_issuer_' || suffix;
    IF EXISTS (SELECT FROM pg_catalog.pg_namespace WHERE nspname = 'provisioning_security')
       OR EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname IN (owner_role, migrator_role, issuer_role))
    THEN
        RAISE EXCEPTION 'Tenant authority bootstrap refuses existing security objects or roles';
    END IF;
    FOREACH role_name IN ARRAY ARRAY[owner_role, migrator_role, issuer_role] LOOP
        EXECUTE pg_catalog.format('CREATE ROLE %I NOLOGIN NOINHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS PASSWORD NULL', role_name);
    END LOOP;
    EXECUTE pg_catalog.format('ALTER ROLE %I CREATEROLE', owner_role);
    EXECUTE pg_catalog.format('GRANT CREATE ON DATABASE %I TO %I', current_database(), owner_role);
    EXECUTE pg_catalog.format('GRANT CONNECT ON DATABASE %I TO %I WITH GRANT OPTION', current_database(), owner_role);
    EXECUTE pg_catalog.format('GRANT CONNECT ON DATABASE %I TO %I', current_database(), issuer_role);
    IF EXISTS (
        SELECT FROM pg_catalog.pg_database database
        CROSS JOIN (VALUES (owner_role), (migrator_role), (issuer_role)) restricted(role_name)
        CROSS JOIN (VALUES ('CONNECT'), ('CREATE'), ('TEMP')) privilege(name)
        WHERE database.datallowconn
          AND pg_catalog.has_database_privilege(restricted.role_name, database.oid, privilege.name)
          AND NOT (database.datname = current_database() AND
              ((restricted.role_name = owner_role AND privilege.name IN ('CONNECT', 'CREATE'))
                OR (restricted.role_name = issuer_role AND privilege.name = 'CONNECT')))
    ) THEN
        RAISE EXCEPTION 'Unexpected database authority for private security roles';
    END IF;
    EXECUTE pg_catalog.format('CREATE SCHEMA provisioning_security AUTHORIZATION %I', migrator_role);
    REVOKE ALL ON SCHEMA provisioning_security FROM PUBLIC;
    EXECUTE pg_catalog.format('GRANT USAGE ON SCHEMA provisioning_security TO %I, %I', owner_role, issuer_role);
    -- These privileges are private even before function ownership is transferred.
    ALTER DEFAULT PRIVILEGES IN SCHEMA provisioning_security REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;
    ALTER DEFAULT PRIVILEGES IN SCHEMA provisioning_security REVOKE USAGE ON TYPES FROM PUBLIC;
END;
$bootstrap$;

CREATE TABLE provisioning_security.authority_requests (
    job_id uuid PRIMARY KEY,
    company_id uuid NOT NULL UNIQUE,
    generation bigint NOT NULL CHECK (generation > 0),
    expires_at timestamptz NOT NULL,
    state text NOT NULL DEFAULT 'PREPARED' CHECK (state IN ('PREPARED', 'CLOSED'))
);
REVOKE ALL ON TABLE provisioning_security.authority_requests FROM PUBLIC;
DO $ownership$
DECLARE suffix text := CASE current_database() WHEN 'hich_erp' THEN 'dev' ELSE 'test' END;
BEGIN
    EXECUTE pg_catalog.format('ALTER TABLE provisioning_security.authority_requests OWNER TO %I', 'hich_security_migrator_' || suffix);
    EXECUTE pg_catalog.format('GRANT SELECT ON provisioning_security.authority_requests TO %I', 'hich_security_owner_' || suffix);
    EXECUTE pg_catalog.format('GRANT UPDATE (state) ON provisioning_security.authority_requests TO %I', 'hich_security_owner_' || suffix);
END;
$ownership$;
\ir tenant_security_capabilities.sql
COMMIT;
