-- Runtime receives a boolean contract, never migration-history access.
CREATE TABLE billing.runtime_compatibility (
    singleton boolean PRIMARY KEY CHECK (singleton),
    manifest text NOT NULL CHECK (manifest ~ '^[0-9a-f]{64}$'),
    history text NOT NULL
);
REVOKE ALL ON billing.runtime_compatibility FROM PUBLIC, hich_runtime, hich_runtime_dev, hich_runtime_test;
CREATE FUNCTION billing.central_history_fingerprint() RETURNS text
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog
AS $body$
    SELECT md5(string_agg(installed_rank::text || ':' || coalesce(version, '') || ':' ||
        type || ':' || coalesce(checksum::text, '') || ':' || success::text, ',' ORDER BY installed_rank))
    FROM billing.flyway_schema_history
$body$;
REVOKE ALL ON FUNCTION billing.central_history_fingerprint() FROM PUBLIC, hich_runtime, hich_runtime_dev, hich_runtime_test;
CREATE FUNCTION billing.runtime_schema_compatible(expected text) RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog
AS $body$
    SELECT coalesce((SELECT manifest = expected AND history = billing.central_history_fingerprint()
        AND NOT EXISTS(SELECT 1 FROM billing.flyway_schema_history WHERE NOT success)
        FROM billing.runtime_compatibility WHERE singleton), false)
$body$;
REVOKE ALL ON FUNCTION billing.runtime_schema_compatible(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION billing.runtime_schema_compatible(text) TO hich_runtime_dev, hich_runtime_test;
