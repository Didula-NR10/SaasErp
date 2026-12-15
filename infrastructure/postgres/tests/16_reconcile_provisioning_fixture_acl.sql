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
\ir functions/cleanup_provisioning_company.sql
COMMIT;
