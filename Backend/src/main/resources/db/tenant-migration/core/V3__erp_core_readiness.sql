-- Additive core marker only. No business feature, tax policy or financial mutation is enabled.
CREATE TABLE erp_core_readiness (
    singleton boolean PRIMARY KEY CHECK (singleton),
    manifest_version integer NOT NULL CHECK (manifest_version = 1),
    resource_digest char(64) NOT NULL CHECK (resource_digest ~ '^[0-9a-f]{64}$'),
    migrated_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
REVOKE ALL ON TABLE erp_core_readiness FROM PUBLIC;
-- A separately authorized job attests the exact bundle after successful migration/inspection.
-- No runtime write grant and no self-attestation from a browser or ordinary tenant connection.
