-- Executed only by the separately authorized Stage 04 job migrator in its assigned schema.
-- Stage 03 validates this exact non-recursive manifest without executing tenant Flyway.
CREATE TABLE tenant_resource_manifest (
    product_code varchar(64) PRIMARY KEY,
    manifest_version integer NOT NULL CHECK (manifest_version > 0),
    resource_digest char(64) NOT NULL CHECK (resource_digest ~ '^[0-9a-f]{64}$'),
    migrated_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
REVOKE ALL ON TABLE tenant_resource_manifest FROM PUBLIC;
