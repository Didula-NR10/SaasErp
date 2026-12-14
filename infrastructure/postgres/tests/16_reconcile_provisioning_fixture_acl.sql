-- Additive isolated cleanup correction for exact admission ACL grantors.
\set ON_ERROR_STOP on
BEGIN;
DO $$ BEGIN IF current_database()<>'hich_erp_test' OR current_user<>session_user OR session_user NOT IN ('hich_dev','postgres') OR NOT (SELECT rolsuper FROM pg_roles WHERE rolname=current_user) OR to_regprocedure('tenant_admission.test_revoke_provisioning_acl(uuid)') IS NOT NULL
 OR (SELECT encode(sha256(convert_to(prosrc,'UTF8')),'hex') FROM pg_proc WHERE oid='tenant_admission.test_cleanup_provisioning_company(uuid)'::regprocedure) IS DISTINCT FROM '8abcc8ca673692bf24f3d8486c1b31d152a1a70edf4ce93a7d65c125985867e1'
 THEN RAISE EXCEPTION 'Isolated cleanup correction rejected';END IF;END;$$;
-- The private test-only helper reads only these two fixture identity columns.
GRANT SELECT(company_id,business_name) ON platform.company_profiles TO hich_security_owner_test;
-- Object ACL GRANTED BY must name current_user on PostgreSQL 17. Execute the
-- fixed revocations under their actual issuing owner, without SET ROLE or broad grants.
CREATE FUNCTION tenant_admission.test_revoke_provisioning_acl(p_company uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE acl_target record;role_pattern text;owner_role name;
BEGIN
 IF current_database()<>'hich_erp_test' OR current_user<>'hich_security_owner_test'
 OR session_user<>'hich_tenant_credential_test_control' OR p_company IS NULL
 OR p_company::text !~ '^0[456]a00000-'
 OR NOT EXISTS(SELECT FROM platform.auth_companies c JOIN platform.company_profiles p ON p.company_id=c.id
 WHERE c.id=p_company AND c.hostname='phase07-'||p_company||'.example.test'
 AND p.business_name='Phase07 native fixture') THEN
 RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Scoped fixture ACL cleanup rejected';END IF;
 role_pattern:='^hich_t_[orm]_'||replace(p_company::text,'-','')||'(_g[0-9]+)?$';
 owner_role:='hich_t_o_'||replace(p_company::text,'-','');
 IF EXISTS(
  SELECT FROM pg_database d
  CROSS JOIN LATERAL aclexplode(COALESCE(d.datacl,acldefault('d',d.datdba))) a
  LEFT JOIN pg_roles grantee ON grantee.oid=a.grantee
  LEFT JOIN pg_roles grantor ON grantor.oid=a.grantor
  WHERE (grantee.rolname ~ role_pattern OR grantor.rolname ~ role_pattern)
  AND NOT (d.datname='hich_erp_test'
   AND grantee.rolname ~ ('^hich_t_[rm]_'||replace(p_company::text,'-','')||'_g[0-9]+$')
   AND grantor.rolname=current_user AND a.privilege_type='CONNECT' AND NOT a.is_grantable)
 ) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unexpected fixture database ACL dependency';END IF;
 FOR acl_target IN SELECT oid,rolname,rolcanlogin,rolsuper,rolcreaterole,rolcreatedb,rolbypassrls FROM pg_roles
 WHERE rolname ~ ('^hich_t_[rm]_'||replace(p_company::text,'-','')||'_g[0-9]+$') LOOP
  IF acl_target.rolcanlogin OR acl_target.rolsuper OR acl_target.rolcreaterole OR acl_target.rolcreatedb OR acl_target.rolbypassrls
  OR EXISTS(SELECT FROM pg_stat_activity WHERE usesysid=acl_target.oid) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Fixture ACL target is not disabled and quiescent';END IF;
  EXECUTE format('REVOKE USAGE ON SCHEMA tenant_admission FROM %I',acl_target.rolname);
  EXECUTE format('REVOKE EXECUTE ON FUNCTION tenant_admission.bind_provisioning_step(uuid),tenant_admission.bind_runtime_connection(uuid),tenant_admission.authorize_tenant_operation(uuid) FROM %I',acl_target.rolname);
 END LOOP;
 IF EXISTS(
  SELECT FROM pg_auth_members membership
  JOIN pg_roles granted ON granted.oid=membership.roleid
  JOIN pg_roles member ON member.oid=membership.member
  JOIN pg_roles grantor ON grantor.oid=membership.grantor
  WHERE granted.rolname=owner_role
   AND member.rolname ~ ('^hich_t_m_'||replace(p_company::text,'-','')||'_g[0-9]+$')
   AND grantor.rolname=current_user
   AND NOT membership.admin_option AND NOT membership.inherit_option AND membership.set_option
 ) THEN
  FOR acl_target IN SELECT member.rolname
   FROM pg_auth_members membership JOIN pg_roles granted ON granted.oid=membership.roleid
   JOIN pg_roles member ON member.oid=membership.member JOIN pg_roles grantor ON grantor.oid=membership.grantor
   WHERE granted.rolname=owner_role
    AND member.rolname ~ ('^hich_t_m_'||replace(p_company::text,'-','')||'_g[0-9]+$')
    AND grantor.rolname=current_user AND NOT membership.admin_option
    AND NOT membership.inherit_option AND membership.set_option
  LOOP
   EXECUTE format('REVOKE %I FROM %I GRANTED BY %I',owner_role,acl_target.rolname,current_user);
  END LOOP;
 END IF;
 FOR acl_target IN SELECT DISTINCT grantee.rolname
 FROM pg_database d
 CROSS JOIN LATERAL aclexplode(COALESCE(d.datacl,acldefault('d',d.datdba))) a
 JOIN pg_roles grantee ON grantee.oid=a.grantee
 JOIN pg_roles grantor ON grantor.oid=a.grantor
 WHERE d.datname='hich_erp_test'
 AND grantee.rolname ~ ('^hich_t_[rm]_'||replace(p_company::text,'-','')||'_g[0-9]+$')
 AND grantor.rolname=current_user AND a.privilege_type='CONNECT' AND NOT a.is_grantable LOOP
  EXECUTE format('REVOKE CONNECT ON DATABASE %I FROM %I GRANTED BY %I',
   current_database(),acl_target.rolname,current_user);
 END LOOP;
 IF EXISTS(
  SELECT FROM pg_database d
  CROSS JOIN LATERAL aclexplode(COALESCE(d.datacl,acldefault('d',d.datdba))) a
  LEFT JOIN pg_roles grantee ON grantee.oid=a.grantee
  LEFT JOIN pg_roles grantor ON grantor.oid=a.grantor
  WHERE grantee.rolname ~ role_pattern OR grantor.rolname ~ role_pattern
 ) OR EXISTS(
  SELECT FROM pg_shdepend dep JOIN pg_roles target ON target.oid=dep.refobjid
  WHERE dep.refclassid='pg_authid'::regclass AND target.rolname ~ role_pattern
  AND dep.classid='pg_database'::regclass
 ) OR EXISTS(
  SELECT FROM pg_auth_members membership JOIN pg_roles granted ON granted.oid=membership.roleid
  JOIN pg_roles member ON member.oid=membership.member
  WHERE granted.rolname=owner_role
   AND member.rolname ~ ('^hich_t_m_'||replace(p_company::text,'-','')||'_g[0-9]+$')
 ) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Fixture database ACL dependency remains';END IF;
END;$$;
REVOKE ALL ON FUNCTION tenant_admission.test_revoke_provisioning_acl(uuid) FROM PUBLIC;
GRANT CREATE ON SCHEMA tenant_admission TO hich_security_owner_test;
ALTER FUNCTION tenant_admission.test_revoke_provisioning_acl(uuid) OWNER TO hich_security_owner_test;
REVOKE CREATE ON SCHEMA tenant_admission FROM hich_security_owner_test;
CREATE OR REPLACE FUNCTION tenant_admission.test_cleanup_provisioning_company(p_company uuid) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,pg_temp AS $$
DECLARE schema_name text;owner_role text;role_pattern text;r record;backend record;workers uuid[];
BEGIN
 IF current_database()<>'hich_erp_test' OR session_user<>'hich_tenant_credential_test_control'
 OR p_company IS NULL OR p_company::text !~ '^0[456]a00000-'
 OR NOT EXISTS(SELECT FROM platform.company_profiles WHERE company_id=p_company AND business_name='Phase07 native fixture') THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Isolated company cleanup scope rejected';END IF;
 schema_name:='tenant_'||replace(p_company::text,'-','');owner_role:='hich_t_o_'||replace(p_company::text,'-','');
 role_pattern:='^hich_t_[orm]_'||replace(p_company::text,'-','')||'(_g[0-9]+)?$';
 IF EXISTS(
  SELECT FROM pg_database d
  CROSS JOIN LATERAL aclexplode(COALESCE(d.datacl,acldefault('d',d.datdba))) a
  LEFT JOIN pg_roles grantee ON grantee.oid=a.grantee
  LEFT JOIN pg_roles grantor ON grantor.oid=a.grantor
  WHERE (grantee.rolname ~ role_pattern OR grantor.rolname ~ role_pattern)
  AND NOT (d.datname='hich_erp_test'
   AND grantee.rolname ~ ('^hich_t_[rm]_'||replace(p_company::text,'-','')||'_g[0-9]+$')
   AND grantor.rolname='hich_security_owner_test'
   AND a.privilege_type='CONNECT' AND NOT a.is_grantable)
 ) THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unexpected fixture database ACL dependency';END IF;
 IF EXISTS(SELECT FROM platform.tenant_pool_generation WHERE company=p_company) THEN
  RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Close scoped runtime pools before cleanup';END IF;
 IF EXISTS(
  SELECT FROM billing.provisioning_outbox event
  JOIN billing.subscriptions subscription ON subscription.id=event.subscription_id
  JOIN platform.tenant_work_claims claim ON claim.event_id=event.id AND claim.claim_token=event.lease_token
  JOIN platform.tenant_workers worker ON worker.id=claim.worker
  WHERE subscription.company_id=p_company AND event.state='PROCESSING'
   AND event.lease_until>clock_timestamp()
   AND tenant_admission.backend_matches(worker.backend_pid,worker.backend_start,'hich_provisioner_test'::name)
 ) THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Close active fixture worker before cleanup';END IF;
 IF EXISTS(SELECT FROM pg_namespace WHERE nspname=schema_name AND pg_get_userbyid(nspowner)<>owner_role)
 OR EXISTS(SELECT FROM pg_namespace WHERE pg_get_userbyid(nspowner)=owner_role AND nspname<>schema_name) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unrecognized schema cleanup rejected';END IF;
 IF EXISTS(
  SELECT FROM pg_auth_members membership
  JOIN pg_roles granted ON granted.oid=membership.roleid
  JOIN pg_roles member ON member.oid=membership.member
  JOIN pg_roles grantor ON grantor.oid=membership.grantor
  WHERE (granted.rolname ~ role_pattern OR member.rolname ~ role_pattern OR grantor.rolname ~ role_pattern)
  AND NOT (
   (granted.rolname ~ role_pattern AND member.rolname='hich_security_owner_test'
    AND grantor.rolname='hich_dev' AND membership.admin_option
    AND NOT membership.inherit_option AND NOT membership.set_option)
   OR (granted.rolname=owner_role
    AND member.rolname ~ ('^hich_t_m_'||replace(p_company::text,'-','')||'_g[0-9]+$')
    AND grantor.rolname='hich_security_owner_test' AND NOT membership.admin_option
    AND NOT membership.inherit_option AND membership.set_option)
  )
 ) THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unexpected fixture role membership dependency';END IF;
 IF (SELECT count(*) FROM pg_roles target JOIN pg_auth_members membership ON membership.roleid=target.oid
     JOIN pg_roles member ON member.oid=membership.member
     JOIN pg_roles grantor ON grantor.oid=membership.grantor
     WHERE target.rolname ~ role_pattern AND member.rolname='hich_security_owner_test'
      AND grantor.rolname='hich_dev' AND membership.admin_option
      AND NOT membership.inherit_option AND NOT membership.set_option)
    <> (SELECT count(*) FROM pg_roles WHERE rolname ~ role_pattern) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Fixture role membership inventory incomplete';END IF;
 IF EXISTS(SELECT FROM pg_roles owner WHERE owner.rolname=owner_role AND (
     (SELECT count(*) FROM pg_default_acl d WHERE d.defaclrole=owner.oid
       AND d.defaclnamespace=0 AND d.defaclobjtype IN ('f','T'))<>2
     OR EXISTS(SELECT FROM pg_default_acl d WHERE d.defaclrole=owner.oid
       AND NOT (d.defaclnamespace=0 AND d.defaclobjtype IN ('f','T')))
     OR EXISTS(SELECT FROM pg_default_acl d CROSS JOIN LATERAL aclexplode(d.defaclacl) a
       WHERE d.defaclrole=owner.oid AND d.defaclnamespace=0 AND d.defaclobjtype IN ('f','T')
       AND NOT (a.grantee=owner.oid AND a.grantor=owner.oid AND NOT a.is_grantable
        AND ((d.defaclobjtype='f' AND a.privilege_type='EXECUTE')
          OR (d.defaclobjtype='T' AND a.privilege_type='USAGE'))))
 )) THEN
  RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unexpected owner default-privilege dependency';END IF;
 IF EXISTS(
  SELECT FROM pg_roles runtime_role
  JOIN pg_namespace n ON n.nspname='tenant_admission'
  CROSS JOIN LATERAL aclexplode(n.nspacl) a
  WHERE runtime_role.rolname ~ ('^hich_t_r_'||replace(p_company::text,'-','')||'_g[0-9]+$')
   AND a.grantee=runtime_role.oid
   AND NOT (a.grantor=(SELECT oid FROM pg_roles WHERE rolname='hich_security_owner_test')
    AND a.privilege_type='USAGE' AND NOT a.is_grantable)
 ) OR EXISTS(
  SELECT FROM pg_roles runtime_role JOIN pg_proc f
   ON f.oid IN ('tenant_admission.bind_runtime_connection(uuid)'::regprocedure,'tenant_admission.authorize_tenant_operation(uuid)'::regprocedure)
  CROSS JOIN LATERAL aclexplode(f.proacl) a
  WHERE runtime_role.rolname ~ ('^hich_t_r_'||replace(p_company::text,'-','')||'_g[0-9]+$')
   AND a.grantee=runtime_role.oid
   AND NOT (a.grantor=(SELECT oid FROM pg_roles WHERE rolname='hich_security_owner_test')
    AND a.privilege_type='EXECUTE' AND NOT a.is_grantable)
 ) OR EXISTS(
  SELECT FROM pg_roles runtime_role JOIN pg_class c ON c.relname='business_probe'
  JOIN pg_namespace n ON n.oid=c.relnamespace AND n.nspname=schema_name
  CROSS JOIN LATERAL aclexplode(c.relacl) a
  WHERE runtime_role.rolname ~ ('^hich_t_r_'||replace(p_company::text,'-','')||'_g[0-9]+$')
   AND a.grantee=runtime_role.oid
   AND NOT (EXISTS(SELECT FROM tenant_admission.provisioning_workload_fixtures fixture
     WHERE fixture.company_id=p_company AND fixture.fixture_digest='phase07-native-128-inventory-rows-v1')
    AND a.grantor=(SELECT oid FROM pg_roles WHERE rolname=owner_role)
    AND a.privilege_type IN ('SELECT','UPDATE') AND NOT a.is_grantable)
 ) OR EXISTS(
  SELECT FROM pg_roles runtime_role JOIN pg_class c ON c.relname='tenant_resource_manifest'
  JOIN pg_namespace n ON n.oid=c.relnamespace AND n.nspname=schema_name
  CROSS JOIN LATERAL aclexplode(c.relacl) a
  WHERE runtime_role.rolname ~ ('^hich_t_r_'||replace(p_company::text,'-','')||'_g[0-9]+$')
   AND a.grantee=runtime_role.oid
   AND NOT (a.grantor=(SELECT oid FROM pg_roles WHERE rolname=owner_role)
    AND a.privilege_type='SELECT' AND NOT a.is_grantable)
 ) THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unexpected runtime fixture ACL';END IF;
 IF EXISTS(
  SELECT FROM pg_shdepend dep JOIN pg_roles target ON target.oid=dep.refobjid
  WHERE dep.refclassid='pg_authid'::regclass AND target.rolname ~ role_pattern
  AND NOT (
   (target.rolname=owner_role AND dep.deptype='o' AND (
     (dep.classid='pg_namespace'::regclass AND dep.objid=to_regnamespace(schema_name))
     OR (dep.classid='pg_class'::regclass AND EXISTS(SELECT FROM pg_class c
         WHERE c.oid=dep.objid AND c.relnamespace=to_regnamespace(schema_name)))
     OR (dep.classid='pg_proc'::regclass AND EXISTS(SELECT FROM pg_proc f
         WHERE f.oid=dep.objid AND f.pronamespace=to_regnamespace(schema_name)))
     OR (dep.classid='pg_type'::regclass AND EXISTS(SELECT FROM pg_type t
         WHERE t.oid=dep.objid AND t.typnamespace=to_regnamespace(schema_name)))
     OR (dep.classid='pg_default_acl'::regclass AND EXISTS(SELECT FROM pg_default_acl d
         WHERE d.oid=dep.objid AND d.defaclrole=target.oid
          AND d.defaclnamespace=0 AND d.defaclobjtype IN ('f','T')))
   ))
   OR (target.rolname ~ ('^hich_t_m_'||replace(p_company::text,'-','')||'_g[0-9]+$')
       AND dep.deptype='a' AND (
        (dep.classid='pg_namespace'::regclass AND dep.objid=to_regnamespace('tenant_admission'))
        OR (dep.classid='pg_proc'::regclass AND dep.objid='tenant_admission.bind_provisioning_step(uuid)'::regprocedure)
        OR (dep.classid='pg_database'::regclass AND dep.objid=(SELECT oid FROM pg_database WHERE datname=current_database()))
       ))
   OR (target.rolname ~ ('^hich_t_r_'||replace(p_company::text,'-','')||'_g[0-9]+$')
       AND dep.deptype='a' AND (
        (dep.classid='pg_database'::regclass AND dep.objid=(SELECT oid FROM pg_database WHERE datname=current_database()))
        OR (dep.classid='pg_namespace'::regclass AND dep.objid=to_regnamespace('tenant_admission'))
        OR (dep.classid='pg_namespace'::regclass AND dep.objid=to_regnamespace(schema_name))
        OR (dep.classid='pg_proc'::regclass AND dep.objid IN ('tenant_admission.bind_runtime_connection(uuid)'::regprocedure,'tenant_admission.authorize_tenant_operation(uuid)'::regprocedure))
        OR (dep.classid='pg_class'::regclass AND EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
         WHERE c.oid=dep.objid AND n.nspname=schema_name AND c.relname='tenant_resource_manifest'))
        OR (dep.classid='pg_class'::regclass AND EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
         JOIN tenant_admission.provisioning_workload_fixtures fixture ON fixture.company_id=p_company
         WHERE c.oid=dep.objid AND n.nspname=schema_name AND c.relname='business_probe'
          AND fixture.fixture_digest='phase07-native-128-inventory-rows-v1'))
       ))
  )
 ) THEN RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unexpected retained fixture role dependency';END IF;
 FOR r IN SELECT oid,rolname,rolsuper,rolcreaterole,rolcreatedb,rolbypassrls FROM pg_roles
 WHERE rolname ~ role_pattern LOOP
  IF r.rolsuper OR r.rolcreaterole OR r.rolcreatedb OR r.rolbypassrls
  OR EXISTS(SELECT FROM pg_database WHERE datdba=r.oid)
  OR EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE c.relowner=r.oid AND n.nspname<>schema_name AND NOT (n.nspname='pg_toast' AND EXISTS(SELECT FROM pg_class base JOIN pg_namespace bn ON bn.oid=base.relnamespace WHERE bn.nspname=schema_name AND (base.reltoastrelid=c.oid OR EXISTS(SELECT FROM pg_index ix WHERE ix.indexrelid=c.oid AND ix.indrelid=base.reltoastrelid)))))
  OR EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE p.proowner=r.oid AND n.nspname<>schema_name)
  OR EXISTS(SELECT FROM pg_type t JOIN pg_namespace n ON n.oid=t.typnamespace WHERE t.typowner=r.oid AND n.nspname<>schema_name) THEN
   RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Unrecognized role cleanup rejected';END IF;
  EXECUTE format('ALTER ROLE %I NOLOGIN PASSWORD NULL',r.rolname);
  FOR backend IN SELECT pid,backend_start FROM pg_stat_activity WHERE usesysid=r.oid LOOP
   PERFORM pg_stat_clear_snapshot();
   IF EXISTS(SELECT FROM pg_stat_activity WHERE pid=backend.pid AND backend_start=backend.backend_start AND usesysid=r.oid) THEN PERFORM pg_terminate_backend(backend.pid,1000);END IF;
  END LOOP;
  PERFORM pg_stat_clear_snapshot();
  IF EXISTS(SELECT FROM pg_stat_activity WHERE usesysid=r.oid) THEN RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Scoped role is not quiescent';END IF;
 END LOOP;
 PERFORM tenant_admission.test_revoke_provisioning_acl(p_company);
 IF to_regnamespace(schema_name) IS NOT NULL THEN EXECUTE format('DROP SCHEMA %I CASCADE',schema_name);END IF;
 FOR r IN SELECT rolname,oid FROM pg_roles WHERE rolname ~ role_pattern ORDER BY rolname LOOP
  EXECUTE format('REVOKE %I FROM hich_security_owner_test GRANTED BY hich_dev',r.rolname);
  IF r.rolname=owner_role THEN
   IF (SELECT count(*) FROM pg_shdepend dep WHERE dep.refclassid='pg_authid'::regclass
       AND dep.refobjid=r.oid AND dep.classid='pg_default_acl'::regclass AND dep.deptype='o'
       AND EXISTS(SELECT FROM pg_default_acl d WHERE d.oid=dep.objid AND d.defaclrole=r.oid
        AND d.defaclnamespace=0 AND d.defaclobjtype IN ('f','T')))<>2
   OR EXISTS(SELECT FROM pg_shdepend dep WHERE dep.refclassid='pg_authid'::regclass
             AND dep.refobjid=r.oid AND dep.classid<>'pg_default_acl'::regclass) THEN
    RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Owner role has unreviewed dependencies';END IF;
   -- The verified two global default-ACL rows are the only remaining owned objects.
   EXECUTE format('DROP OWNED BY %I RESTRICT',r.rolname);
  ELSIF EXISTS(SELECT FROM pg_shdepend dep WHERE dep.refclassid='pg_authid'::regclass
               AND dep.refobjid=r.oid) THEN
   RAISE EXCEPTION USING ERRCODE='42501',MESSAGE='Non-owner fixture role has unreviewed dependencies';
  END IF;
  IF EXISTS(SELECT FROM pg_auth_members m WHERE m.roleid=r.oid OR m.member=r.oid OR m.grantor=r.oid)
  OR EXISTS(SELECT FROM pg_shdepend dep WHERE dep.refclassid='pg_authid'::regclass AND dep.refobjid=r.oid) THEN
   RAISE EXCEPTION USING ERRCODE='55000',MESSAGE='Fixture role dependencies remain before DROP ROLE';END IF;
  EXECUTE format('DROP ROLE %I',r.rolname);
 END LOOP;
 SELECT array_agg(DISTINCT worker) INTO workers FROM platform.tenant_provisioning_attempts WHERE company_id=p_company;
 ALTER TABLE billing.tenant_activation_receipts DISABLE TRIGGER tenant_receipt_immutable;
 DELETE FROM billing.tenant_activation_receipts WHERE company_id=p_company;
 ALTER TABLE billing.tenant_activation_receipts ENABLE TRIGGER tenant_receipt_immutable;
 DELETE FROM platform.tenant_operation_contexts WHERE company_id=p_company;
 DELETE FROM platform.tenant_ingress_attestations WHERE company_id=p_company;
 DELETE FROM platform.tenant_provisioning_audit WHERE company_id=p_company;
 DELETE FROM platform.tenant_work_claims claim WHERE claim.event_id IN
  (SELECT event.id FROM billing.provisioning_outbox event JOIN billing.subscriptions subscription ON subscription.id=event.subscription_id
   WHERE subscription.company_id=p_company);
 DELETE FROM platform.tenant_provisioning_attempts WHERE company_id=p_company;
 DELETE FROM platform.tenant_runtime_renewals WHERE company_id=p_company;
 DELETE FROM platform.tenant_runtime_credentials WHERE company=p_company;
 DELETE FROM provisioning_security.migration_credential_envelopes WHERE job_id IN (SELECT job_id FROM provisioning_security.credential_jobs WHERE company_id=p_company);
 DELETE FROM provisioning_security.credential_jobs WHERE company_id=p_company;
 DELETE FROM provisioning_security.authority_requests WHERE company_id=p_company;
 DELETE FROM platform.tenant_initialization_audit WHERE company_id=p_company;
 DELETE FROM platform.tenant_initialization_receipts WHERE company_id=p_company;
 DELETE FROM platform.tenant_product_resources WHERE company_id=p_company;
 DELETE FROM platform.tenant_host_reservations WHERE company_id=p_company;
 DELETE FROM platform.tenant_registry WHERE company_id=p_company;
 DELETE FROM platform.tenant_budget_instance b WHERE b.id=ANY(workers) AND NOT EXISTS(SELECT FROM platform.tenant_provisioning_attempts a WHERE a.worker=b.id)
 AND NOT EXISTS(SELECT FROM platform.tenant_workers w JOIN pg_stat_activity p ON p.pid=w.backend_pid AND p.backend_start=w.backend_start WHERE w.id=b.id);
END;$$;
COMMIT;
