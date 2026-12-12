-- Stage 03: dormant registry/initialization contracts. No worker, publication or entitlement activation.
CREATE TABLE platform.tenant_migration_manifests (
 product_code text NOT NULL, version integer NOT NULL CHECK(version=1),
 location text NOT NULL CHECK(location='classpath:db/tenant-migration/foundation'),
 digest text NOT NULL CHECK(digest ~ '^[0-9a-f]{64}$'), PRIMARY KEY(product_code,version),
 CHECK(product_code IN ('mobile_shop','salon'))
);
INSERT INTO platform.tenant_migration_manifests VALUES
 ('mobile_shop',1,'classpath:db/tenant-migration/foundation','7d80baded653c7e1a15fc58c252f73733fd74d81fadeb65de87a1551a94472fd'),
 ('salon',1,'classpath:db/tenant-migration/foundation','7d80baded653c7e1a15fc58c252f73733fd74d81fadeb65de87a1551a94472fd');
CREATE TABLE platform.tenant_registry (
 company_id uuid PRIMARY KEY REFERENCES platform.auth_companies(id),
 schema_name name NOT NULL UNIQUE, foundation_job uuid NOT NULL UNIQUE DEFAULT gen_random_uuid(),
 generation bigint NOT NULL DEFAULT 1 CHECK(generation=1),
 state text NOT NULL DEFAULT 'RESERVED' CHECK(state IN ('RESERVED','INITIALIZING','BASE_READY','RETRY_WAIT','QUARANTINED','MAINTENANCE')),
 failure_code text CHECK(failure_code IN ('UNRECOGNIZED_SCHEMA','HOST_CONFLICT','FOUNDATION_CHANGED')),
 created_at timestamptz NOT NULL DEFAULT clock_timestamp(), initialized_at timestamptz,
 CHECK(schema_name::text='tenant_'||replace(company_id::text,'-','')),
 CHECK((state='QUARANTINED')=(failure_code IS NOT NULL))
);
CREATE TABLE platform.tenant_product_resources (
 company_id uuid NOT NULL REFERENCES platform.tenant_registry(company_id),
 product_code text NOT NULL, manifest_version integer NOT NULL,
 manifest_digest text NOT NULL CHECK(manifest_digest ~ '^[0-9a-f]{64}$'),
 state text NOT NULL DEFAULT 'NOT_PROVISIONED' CHECK(state IN ('NOT_PROVISIONED','PROVISIONING','MIGRATED','READY','RETRY_WAIT','QUARANTINED')),
 PRIMARY KEY(company_id,product_code),
 FOREIGN KEY(product_code,manifest_version) REFERENCES platform.tenant_migration_manifests(product_code,version)
);
CREATE TABLE platform.tenant_initialization_receipts (
 event_id uuid NOT NULL, event_version integer NOT NULL CHECK(event_version=1),
 company_id uuid NOT NULL, product_code text NOT NULL,
 PRIMARY KEY(event_id,event_version),
 FOREIGN KEY(company_id,product_code) REFERENCES platform.tenant_product_resources(company_id,product_code)
);
CREATE TABLE platform.tenant_host_reservations (
 hostname text PRIMARY KEY CHECK(length(hostname)<=253),
 company_id uuid NOT NULL UNIQUE REFERENCES platform.tenant_registry(company_id),
 state text NOT NULL DEFAULT 'RESERVED' CHECK(state IN ('RESERVED','VERIFIED_PORTAL','ERP_PUBLISHED','HELD'))
);
CREATE TABLE platform.tenant_initialization_audit (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), company_id uuid NOT NULL,
 event_id uuid NOT NULL, generation bigint NOT NULL, manifest_digest text NOT NULL,
 service_identity name NOT NULL, action text NOT NULL CHECK(action IN ('RESERVE','BASE_READY','QUARANTINE')),
 correlation_id uuid NOT NULL, occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
REVOKE ALL ON platform.tenant_registry,platform.tenant_migration_manifests,
 platform.tenant_product_resources,platform.tenant_initialization_receipts,
 platform.tenant_host_reservations,platform.tenant_initialization_audit FROM PUBLIC,hich_runtime;

CREATE FUNCTION platform.guard_tenant_lifecycle() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
 IF (to_jsonb(NEW)-'state'-'failure_code'-'initialized_at') IS DISTINCT FROM
    (to_jsonb(OLD)-'state'-'failure_code'-'initialized_at') THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Tenant binding is immutable'; END IF;
 IF NEW.state<>OLD.state AND NOT (
   (OLD.state='RESERVED' AND NEW.state IN ('INITIALIZING','QUARANTINED')) OR
   (OLD.state='INITIALIZING' AND NEW.state IN ('BASE_READY','RETRY_WAIT','QUARANTINED')) OR
   (OLD.state='RETRY_WAIT' AND NEW.state IN ('INITIALIZING','QUARANTINED')) OR
   (OLD.state='BASE_READY' AND NEW.state IN ('MAINTENANCE','QUARANTINED')) OR
   (OLD.state='MAINTENANCE' AND NEW.state IN ('BASE_READY','QUARANTINED'))) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Tenant lifecycle transition rejected'; END IF;
 RETURN NEW;
END;$$;
CREATE TRIGGER tenant_registry_lifecycle BEFORE UPDATE ON platform.tenant_registry
 FOR EACH ROW EXECUTE FUNCTION platform.guard_tenant_lifecycle();
CREATE FUNCTION platform.guard_product_lifecycle() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
 IF (to_jsonb(NEW)-'state') IS DISTINCT FROM (to_jsonb(OLD)-'state') THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Resource manifest binding is immutable'; END IF;
 IF NEW.state<>OLD.state AND NOT (
   (OLD.state='NOT_PROVISIONED' AND NEW.state IN ('PROVISIONING','QUARANTINED')) OR
   (OLD.state='PROVISIONING' AND NEW.state IN ('MIGRATED','RETRY_WAIT','QUARANTINED')) OR
   (OLD.state='MIGRATED' AND NEW.state IN ('READY','QUARANTINED')) OR
   (OLD.state='READY' AND NEW.state='QUARANTINED') OR
   (OLD.state='RETRY_WAIT' AND NEW.state IN ('PROVISIONING','QUARANTINED'))) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Resource lifecycle transition rejected'; END IF;
 RETURN NEW;
END;$$;
CREATE TRIGGER tenant_product_lifecycle BEFORE UPDATE ON platform.tenant_product_resources
 FOR EACH ROW EXECUTE FUNCTION platform.guard_product_lifecycle();
CREATE FUNCTION platform.guard_tenant_host() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
 IF NEW.hostname<>OLD.hostname OR NEW.company_id<>OLD.company_id
    OR (NEW.state<>OLD.state AND NOT ((OLD.state='RESERVED' AND NEW.state IN ('VERIFIED_PORTAL','HELD'))
       OR(OLD.state='VERIFIED_PORTAL' AND NEW.state IN ('ERP_PUBLISHED','HELD'))
       OR(OLD.state='ERP_PUBLISHED' AND NEW.state='HELD'))) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Host reservation transition rejected';END IF;
 RETURN NEW;
END;$$;
CREATE TRIGGER tenant_host_lifecycle BEFORE UPDATE ON platform.tenant_host_reservations
 FOR EACH ROW EXECUTE FUNCTION platform.guard_tenant_host();
REVOKE ALL ON FUNCTION platform.guard_tenant_lifecycle(),platform.guard_product_lifecycle(),platform.guard_tenant_host() FROM PUBLIC;

-- Targets come exclusively from the existing verified billing event, never client tenant/schema/path values.
CREATE FUNCTION platform.reserve_tenant_resource(p_event uuid,p_token uuid,p_correlation uuid)
RETURNS TABLE(company_id uuid,schema_name name,foundation_job uuid,generation bigint,foundation_state text,
 product_code text,resource_state text,manifest_digest text,lease_until timestamptz)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE c uuid; product text; host text; existing platform.tenant_registry%ROWTYPE;
 manifest platform.tenant_migration_manifests%ROWTYPE; suffix text; role_prefix text;
 deadline timestamptz; first_receipt bigint;
BEGIN
 suffix:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
 IF suffix IS NULL OR session_user<>'hich_issuer_'||suffix OR p_event IS NULL OR p_token IS NULL OR p_correlation IS NULL
    OR current_setting('statement_timeout')::interval NOT BETWEEN interval '1 millisecond' AND interval '15 seconds' THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Tenant reservation authority rejected';END IF;
 SELECT s.company_id,p.code INTO c,product FROM billing.provisioning_outbox e
 JOIN billing.subscriptions s ON s.id=e.subscription_id JOIN platform.catalog_products p ON p.id=s.product_id WHERE e.id=p_event;
 IF NOT FOUND OR NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_FOUNDATION|'||c,0)) THEN
  RAISE EXCEPTION USING ERRCODE='55P03',MESSAGE='Tenant reservation unavailable';END IF;
 IF NOT billing.provisioning_eligibility(p_event,p_token) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Verified tenant initialization eligibility rejected';END IF;
 SELECT e.lease_until INTO deadline FROM billing.provisioning_outbox e WHERE e.id=p_event;
 IF deadline<clock_timestamp()+interval '20 seconds' THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Insufficient tenant initialization lease';END IF;
 SELECT * INTO manifest FROM platform.tenant_migration_manifests m WHERE m.product_code=product AND m.version=1;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Product migration manifest is not approved';END IF;
 SELECT a.hostname INTO host FROM platform.auth_companies a WHERE a.id=c;
 IF host IS NULL OR length(host)>253 OR host !~ '^[a-z0-9]+(-[a-z0-9]+)*(\.[a-z0-9]+(-[a-z0-9]+)*)+$'
    OR EXISTS(SELECT FROM unnest(string_to_array(host,'.')) label WHERE length(label)>63)
    OR split_part(host,'.',1) IN ('www','api','admin','auth','platform','billing','support','status','static','assets','erp','login','logout') THEN
  RAISE EXCEPTION USING ERRCODE='22023',MESSAGE='Reserved or invalid tenant host';END IF;
 INSERT INTO platform.tenant_registry(company_id,schema_name) VALUES(c,('tenant_'||replace(c::text,'-',''))::name)
 ON CONFLICT ON CONSTRAINT tenant_registry_pkey DO NOTHING;
 SELECT * INTO existing FROM platform.tenant_registry r WHERE r.company_id=c FOR UPDATE NOWAIT;
 IF existing.state='RESERVED' AND EXISTS(SELECT FROM pg_namespace WHERE nspname=existing.schema_name) THEN
  UPDATE platform.tenant_registry SET state='QUARANTINED',failure_code='UNRECOGNIZED_SCHEMA' WHERE tenant_registry.company_id=c;
 END IF;
 INSERT INTO platform.tenant_product_resources(company_id,product_code,manifest_version,manifest_digest)
 VALUES(c,product,1,manifest.digest) ON CONFLICT ON CONSTRAINT tenant_product_resources_pkey DO NOTHING;
 IF EXISTS(SELECT FROM platform.tenant_product_resources r WHERE r.company_id=c AND r.product_code=product
     AND (r.manifest_version<>1 OR r.manifest_digest<>manifest.digest)) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Tenant resource manifest changed';END IF;
 INSERT INTO platform.tenant_host_reservations(hostname,company_id) VALUES(host,c) ON CONFLICT DO NOTHING;
 IF NOT EXISTS(SELECT FROM platform.tenant_host_reservations h WHERE h.hostname=host AND h.company_id=c AND h.state<>'HELD') THEN
  UPDATE platform.tenant_registry SET state='QUARANTINED',failure_code='HOST_CONFLICT' WHERE tenant_registry.company_id=c;
 END IF;
 SELECT * INTO existing FROM platform.tenant_registry r WHERE r.company_id=c;
 IF existing.state='QUARANTINED' THEN UPDATE platform.tenant_product_resources SET state='QUARANTINED' WHERE tenant_product_resources.company_id=c;END IF;
 IF EXISTS(SELECT FROM platform.tenant_initialization_receipts e WHERE e.event_id=p_event AND e.event_version=1
   AND (e.company_id<>c OR e.product_code<>product)) THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Event receipt binding changed';END IF;
 INSERT INTO platform.tenant_initialization_receipts VALUES(p_event,1,c,product) ON CONFLICT DO NOTHING;
 GET DIAGNOSTICS first_receipt = ROW_COUNT;
 IF first_receipt>0 THEN INSERT INTO platform.tenant_initialization_audit(company_id,event_id,generation,manifest_digest,service_identity,action,correlation_id)
 VALUES(c,p_event,existing.generation,manifest.digest,session_user,CASE WHEN existing.state='QUARANTINED' THEN 'QUARANTINE' ELSE 'RESERVE' END,p_correlation);END IF;
 RETURN QUERY SELECT r.company_id,r.schema_name,r.foundation_job,r.generation,r.state,product,res.state,res.manifest_digest,deadline
 FROM platform.tenant_registry r JOIN platform.tenant_product_resources res ON res.company_id=r.company_id AND res.product_code=product WHERE r.company_id=c;
END;$$;
REVOKE ALL ON FUNCTION platform.reserve_tenant_resource(uuid,uuid,uuid) FROM PUBLIC,hich_runtime;
-- CI installs issuer/security roles after central migrations; the additive bootstrap grants this exact function then.
DO $$ DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN IF EXISTS(SELECT FROM pg_roles WHERE rolname='hich_issuer_'||suffix) THEN
 EXECUTE format('GRANT EXECUTE ON FUNCTION platform.reserve_tenant_resource(uuid,uuid,uuid) TO %I','hich_issuer_'||suffix);
END IF;END;$$;
