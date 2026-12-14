-- Additive metadata and fixed capabilities. Administrative role control is installed separately.
ALTER TABLE platform.tenant_migration_manifests DROP CONSTRAINT tenant_migration_manifests_version_check;
ALTER TABLE platform.tenant_migration_manifests ADD CONSTRAINT tenant_manifest_versions CHECK(version IN (1,2));
INSERT INTO platform.tenant_migration_manifests VALUES
 ('mobile_shop',2,'classpath:db/tenant-migration/foundation','befc2cfa91b5a051222e9ae279ce500291d8264440785d7ff4c6ec505f61d051'),
 ('salon',2,'classpath:db/tenant-migration/foundation','befc2cfa91b5a051222e9ae279ce500291d8264440785d7ff4c6ec505f61d051');
CREATE TABLE platform.tenant_workers (
 id uuid PRIMARY KEY, backend_pid integer NOT NULL, backend_start timestamptz NOT NULL,
 created_at timestamptz NOT NULL DEFAULT clock_timestamp(), UNIQUE(backend_pid,backend_start)
);
CREATE TABLE platform.tenant_work_claims (
 event_id uuid NOT NULL,claim_token uuid NOT NULL,worker uuid NOT NULL REFERENCES platform.tenant_workers(id),
 PRIMARY KEY(event_id,claim_token)
);
CREATE TABLE platform.tenant_provisioning_attempts (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),event_id uuid NOT NULL,claim_token uuid NOT NULL,
 company_id uuid NOT NULL REFERENCES platform.tenant_registry(company_id),product_code text NOT NULL,
 generation bigint NOT NULL CHECK(generation>0),worker uuid NOT NULL REFERENCES platform.tenant_workers(id),
 migration_job uuid NOT NULL UNIQUE DEFAULT gen_random_uuid(),runtime_job uuid NOT NULL UNIQUE DEFAULT gen_random_uuid(),
 state text NOT NULL CHECK(state IN ('CLAIMED','EXECUTING','MIGRATED','COMPLETED','REVIEW','FENCED','QUARANTINED')),
 lease_until timestamptz NOT NULL, migration_pid integer,migration_start timestamptz,step_deadline timestamptz,
 manifest_digest text NOT NULL CHECK(manifest_digest ~ '^[0-9a-f]{64}$'),
 correlation_id uuid NOT NULL DEFAULT gen_random_uuid(),created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
 UNIQUE(event_id,claim_token),UNIQUE(company_id,generation)
);
CREATE UNIQUE INDEX tenant_one_executor ON platform.tenant_provisioning_attempts(company_id)
 WHERE state IN ('CLAIMED','EXECUTING','MIGRATED');
CREATE TABLE platform.tenant_provisioning_audit (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),attempt_id uuid NOT NULL,event_id uuid NOT NULL,
 company_id uuid NOT NULL,generation bigint NOT NULL,manifest_digest text NOT NULL,
 service_identity name NOT NULL,action text NOT NULL,correlation_id uuid NOT NULL,
 occurred_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
-- External ingress evidence is written by the separate deployment authority, never the worker.
CREATE TABLE platform.tenant_ingress_attestations (
 company_id uuid PRIMARY KEY REFERENCES platform.tenant_registry(company_id),hostname text NOT NULL,
 evidence_digest text NOT NULL CHECK(evidence_digest ~ '^[0-9a-f]{64}$'),verified_by name NOT NULL,
 verified_until timestamptz NOT NULL
);
REVOKE ALL ON platform.tenant_workers,platform.tenant_work_claims,platform.tenant_provisioning_attempts,
 platform.tenant_provisioning_audit,platform.tenant_ingress_attestations FROM PUBLIC,hich_runtime;
CREATE OR REPLACE FUNCTION platform.guard_product_lifecycle() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
 IF (to_jsonb(NEW)-'state') IS DISTINCT FROM (to_jsonb(OLD)-'state') AND NOT (
  OLD.state='NOT_PROVISIONED' AND NEW.state='PROVISIONING' AND OLD.manifest_version=1 AND NEW.manifest_version=2
  AND NEW.company_id=OLD.company_id AND NEW.product_code=OLD.product_code
  AND EXISTS(SELECT FROM platform.tenant_migration_manifests m WHERE m.product_code=NEW.product_code AND m.version=2 AND m.digest=NEW.manifest_digest)) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Resource manifest binding is immutable';END IF;
 IF NEW.state<>OLD.state AND NOT ((OLD.state='NOT_PROVISIONED' AND NEW.state IN ('PROVISIONING','QUARANTINED'))
  OR(OLD.state='PROVISIONING' AND NEW.state IN ('MIGRATED','RETRY_WAIT','QUARANTINED'))
  OR(OLD.state='MIGRATED' AND NEW.state IN ('READY','QUARANTINED'))
  OR(OLD.state='READY' AND NEW.state='QUARANTINED') OR(OLD.state='RETRY_WAIT' AND NEW.state IN ('PROVISIONING','QUARANTINED'))) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Resource lifecycle transition rejected';END IF;
 RETURN NEW;
END;$$;
CREATE TABLE platform.tenant_runtime_renewals (
 job_id uuid PRIMARY KEY,company_id uuid NOT NULL REFERENCES platform.tenant_registry(company_id),
 generation bigint NOT NULL,deadline timestamptz NOT NULL,expires_at timestamptz NOT NULL,
 state text NOT NULL CHECK(state IN ('PENDING','COMPLETED','REVOKED'))
);
CREATE UNIQUE INDEX tenant_one_runtime_renewal ON platform.tenant_runtime_renewals(company_id) WHERE state='PENDING';
REVOKE ALL ON platform.tenant_runtime_renewals FROM PUBLIC,hich_runtime;
CREATE FUNCTION platform.provisioning_identity(p_kind text) RETURNS void
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
DECLARE suffix text:=CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END;
BEGIN
 IF suffix IS NULL OR p_kind IS NULL OR p_kind NOT IN ('issuer','provisioner') OR session_user<>'hich_'||p_kind||'_'||suffix
  OR current_setting('statement_timeout')::interval NOT BETWEEN interval '1 millisecond' AND interval '15 seconds' THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Provisioning authority rejected';END IF;
END;$$;
CREATE FUNCTION platform.attach_tenant_worker(p_worker uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE started timestamptz;
BEGIN
 PERFORM platform.provisioning_identity('provisioner');
 SELECT backend_start INTO STRICT started FROM pg_stat_activity WHERE pid=pg_backend_pid();
 IF EXISTS(SELECT FROM platform.tenant_workers WHERE id=p_worker AND backend_pid=pg_backend_pid() AND backend_start=started) THEN RETURN;END IF;
 PERFORM platform.register_tenant_budget(p_worker,0,2,1);
 INSERT INTO platform.tenant_workers VALUES(p_worker,pg_backend_pid(),started,clock_timestamp());
END;$$;
CREATE FUNCTION platform.reserve_provisioning_nonce(p_job uuid,p_version text) RETURNS bytea
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE key_purpose text;n bigint;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT CASE WHEN migration_job=p_job THEN 'MIGRATION' ELSE 'RUNTIME' END INTO key_purpose
 FROM platform.tenant_provisioning_attempts a WHERE p_job IN (migration_job,runtime_job)
 AND a.state IN ('CLAIMED','EXECUTING','MIGRATED') AND a.lease_until>=clock_timestamp()+interval '20 seconds'
 AND EXISTS(SELECT FROM billing.provisioning_outbox e WHERE e.id=a.event_id AND e.state='PROCESSING' AND e.lease_token=a.claim_token AND e.lease_until=a.lease_until);
 IF key_purpose IS NULL THEN SELECT 'RUNTIME' INTO key_purpose FROM platform.tenant_runtime_renewals WHERE job_id=p_job AND state='PENDING' AND deadline>=clock_timestamp()+interval '20 seconds';END IF;
 IF key_purpose IS NULL OR p_version IS NULL OR p_version !~ '^[a-zA-Z0-9_-]{1,64}$'
 OR current_setting('fsync')<>'on' OR current_setting('synchronous_commit') NOT IN ('on','remote_apply','remote_write') THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Provisioning nonce authority rejected';END IF;
 UPDATE platform.tenant_credential_nonce SET counter=counter+1 WHERE tenant_credential_nonce.purpose=key_purpose
 AND key_version=p_version AND counter<9223372036854775807 RETURNING counter INTO n;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Provisioning nonce unavailable';END IF;
 RETURN decode('00000000'||lpad(to_hex(n),16,'0'),'hex');
END;$$;
CREATE FUNCTION tenant_admission.bind_provisioning_step(p_attempt uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE a platform.tenant_provisioning_attempts%ROWTYPE;expected text;started timestamptz;
BEGIN
 SELECT * INTO a FROM platform.tenant_provisioning_attempts WHERE id=p_attempt FOR UPDATE NOWAIT;
 IF NOT FOUND THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Migration assignment unavailable';END IF;
 expected:='hich_'||CASE current_database() WHEN 'hich_erp' THEN 'd' WHEN 'hich_erp_test' THEN 't' END||'_m_'||replace(a.company_id::text,'-','')||'_g'||a.generation;
 IF expected IS NULL OR session_user<>expected OR a.state NOT IN ('CLAIMED','EXECUTING')
  OR a.lease_until<clock_timestamp()+interval '20 seconds'
  OR NOT EXISTS(SELECT FROM billing.provisioning_outbox e WHERE e.id=a.event_id AND e.lease_token=a.claim_token AND e.state='PROCESSING' AND e.lease_until=a.lease_until)
  OR NOT pg_try_advisory_xact_lock(hashtextextended('TENANT_EXECUTION|'||a.company_id,0)) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Migration assignment fence rejected';END IF;
 SELECT backend_start INTO STRICT started FROM pg_stat_activity WHERE pid=pg_backend_pid();
 IF a.migration_pid IS NOT NULL AND (a.migration_pid<>pg_backend_pid() OR a.migration_start IS DISTINCT FROM started) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Competing migration session rejected';END IF;
 UPDATE platform.tenant_provisioning_attempts SET state='EXECUTING',migration_pid=pg_backend_pid(),migration_start=started,
 step_deadline=least(clock_timestamp()+interval '15 seconds',lease_until) WHERE id=p_attempt;
 RETURN true;
END;$$;
CREATE FUNCTION platform.quarantine_tenant_attempt(p_attempt uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp SET lock_timeout='1s' AS $$
DECLARE a platform.tenant_provisioning_attempts%ROWTYPE;
BEGIN
 PERFORM platform.provisioning_identity('issuer');
 SELECT * INTO STRICT a FROM platform.tenant_provisioning_attempts WHERE id=p_attempt FOR UPDATE NOWAIT;
 IF NOT EXISTS(SELECT FROM billing.provisioning_outbox WHERE id=a.event_id AND state='PROCESSING' AND lease_token=a.claim_token AND lease_until>clock_timestamp()) THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Quarantine assignment is stale';END IF;
 UPDATE platform.tenant_registry SET state='QUARANTINED',failure_code='FOUNDATION_CHANGED' WHERE company_id=a.company_id AND state<>'QUARANTINED';
 UPDATE platform.tenant_product_resources SET state='QUARANTINED' WHERE company_id=a.company_id AND state<>'QUARANTINED';
 UPDATE platform.tenant_provisioning_attempts SET state='QUARANTINED' WHERE id=a.id;
 INSERT INTO platform.tenant_provisioning_audit(attempt_id,event_id,company_id,generation,manifest_digest,service_identity,action,correlation_id)
 VALUES(a.id,a.event_id,a.company_id,a.generation,a.manifest_digest,session_user,'QUARANTINE',a.correlation_id);
END;$$;
REVOKE ALL ON FUNCTION platform.provisioning_identity(text),platform.attach_tenant_worker(uuid),
 platform.reserve_provisioning_nonce(uuid,text),tenant_admission.bind_provisioning_step(uuid),platform.quarantine_tenant_attempt(uuid) FROM PUBLIC,hich_runtime;

CREATE OR REPLACE FUNCTION platform.reserve_tenant_resource(p_event uuid,p_token uuid,p_correlation uuid)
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
 SELECT * INTO manifest FROM platform.tenant_migration_manifests m WHERE m.product_code=product AND m.version=COALESCE((SELECT pr.manifest_version FROM platform.tenant_product_resources pr WHERE pr.company_id=c AND pr.product_code=product),1);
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
 VALUES(c,product,manifest.version,manifest.digest) ON CONFLICT ON CONSTRAINT tenant_product_resources_pkey DO NOTHING;
 IF EXISTS(SELECT FROM platform.tenant_product_resources r WHERE r.company_id=c AND r.product_code=product
     AND (r.manifest_version<>manifest.version OR r.manifest_digest<>manifest.digest)) THEN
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
