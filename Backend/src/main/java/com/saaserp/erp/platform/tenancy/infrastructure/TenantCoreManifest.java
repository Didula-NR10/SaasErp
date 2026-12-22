package com.saaserp.erp.platform.tenancy.infrastructure;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/** Separate additive core bundle. Original foundation bytes and digest remain unchanged. */
public final class TenantCoreManifest {
    public static final String LOCATION = "classpath:db/tenant-migration/core";
    private static final List<String> FILES = List.of("V3__erp_core_readiness.sql");
    private static final String EXPECTED = "03706ada347476bcbc1f576454af304dae73c5179f25534396c3d6d9d71cf326";
    private static final String VERIFIED = verify();
    private TenantCoreManifest() { }

    public static String digest() { return VERIFIED; }

    private static String verify() {
        try {
            var resources = new PathMatchingResourcePatternResolver().getResources("classpath*:db/tenant-migration/core/*");
            Arrays.sort(resources, java.util.Comparator.comparing(org.springframework.core.io.Resource::getFilename));
            if (!FILES.equals(Arrays.stream(resources).map(org.springframework.core.io.Resource::getFilename).toList())) {
                throw new IllegalStateException();
            }
            var hash = MessageDigest.getInstance("SHA-256");
            for (var resource : resources) {
                hash.update(resource.getFilename().getBytes(StandardCharsets.UTF_8)); hash.update((byte) 0);
                try (var input = resource.getInputStream()) { hash.update(input.readAllBytes()); }
                hash.update((byte) 0);
            }
            String actual=HexFormat.of().formatHex(hash.digest());
            if(!EXPECTED.equals(actual))throw new IllegalStateException();
            return actual;
        } catch (Exception failure) { throw new IllegalStateException("ERP core manifest rejected"); }
    }
    public static void requirePrerequisites(java.sql.Connection connection) throws java.sql.SQLException {
        try(var query=connection.prepareStatement("SELECT count(*)=13 AND bool_and(encode(sha256(convert_to(p.prosrc,'UTF8')),'hex')=e.digest AND p.prosecdef AND p.proconfig=CASE e.config WHEN 'S' THEN ARRAY['search_path=pg_catalog, pg_temp','createrole_self_grant=','lock_timeout=1s'] WHEN 'P' THEN ARRAY['search_path=pg_catalog, pg_temp'] ELSE ARRAY['search_path=pg_catalog, pg_temp','lock_timeout=1s'] END AND r.rolname=e.owner_prefix||CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END AND NOT r.rolsuper AND NOT r.rolcreatedb AND NOT r.rolbypassrls AND NOT r.rolreplication AND NOT r.rolinherit AND r.rolcanlogin=(e.config<>'S') AND r.rolcreaterole=(e.config='S') AND NOT EXISTS(SELECT FROM aclexplode(COALESCE(p.proacl,acldefault('f',p.proowner))) acl WHERE acl.grantee=0 OR acl.privilege_type<>'EXECUTE')) FROM (VALUES ('platform','guard_tenant_migration_history','',?,'hich_migrator_','P'),('provisioning_security','inspect_owned_tenant_schema','2950 25',?,'hich_security_owner_','S'),('provisioning_security','activate_tenant_attempt','2950',?,'hich_security_owner_','S'),('provisioning_security','finalize_runtime_renewal','2950',?,'hich_security_owner_','S'),('tenant_admission','bind_provisioning_step','2950',?,'hich_migrator_','L'),('platform','enforce_tenant_migration_session','',?,'hich_migrator_','L'),('provisioning_security','prepare_tenant_attempt','2950 2950',?,'hich_security_owner_','S'),('billing','claim_tenant_work','2950',?,'hich_migrator_','L'),('provisioning_security','prepare_core_upgrade','2950 2950',?,'hich_security_owner_','S'),('provisioning_security','configure_core_upgrade','2950 2950',?,'hich_security_owner_','S'),('provisioning_security','inspect_core_upgrade','2950 2950',?,'hich_security_owner_','S'),('provisioning_security','finish_core_upgrade','2950 2950 25',?,'hich_security_owner_','S'),('platform','reserve_tenant_resource','2950 2950 2950',?,'hich_migrator_','L')) e(namespace,name,args,digest,owner_prefix,config) JOIN pg_namespace n ON n.nspname=e.namespace JOIN pg_proc p ON p.pronamespace=n.oid AND p.proname=e.name AND p.proargtypes::text=e.args JOIN pg_roles r ON r.oid=p.proowner")) {
            query.setString(1,"490d99a5ba55948c14622da0ace752af8218aa66586adfcf29d0b0d23e662d09");
            query.setString(2,"556e35c3e9edba7957df88f75a179b9d4a893d057f1c38eeb201924e7cecc939");
            query.setString(3,"9ac7d01d2b41cd68aa287f154006d648cf497ac7db503475bc08bf22e7420371");
            query.setString(4,"b0c76ae8cf7c924d06b48c561d02652ea57a10566b733e3e6ee3690be0058ba0");
            query.setString(5,"c19b16dfe52c494d9d210137d41e1e2e9451e52ceee7573cf9d2b04ce90e605b");
            query.setString(6,"1220cbea239118de7e5125542f8be3064f429ed03f95296bedfd483304b029e8");
            query.setString(7,"f23a8275d7bd870187bcbefa89e19f6d6ac41ccb1dbe13fc9290dd64f7c42cb5");
            query.setString(8,"fecbcae1c7a73f658fc4c2f456eef15272dab2a3de5b2ce91b3a60c9d39e8e03");
            query.setString(9,"e81edb882937246e5795d0f4c8130cab64f3bbbd1392ef1a6844385f4c130258");
            query.setString(10,"ac1524253965b725ffd41ee4d7eb8c7de9690f95b4f6df85fde94ca359619397");
            query.setString(11,"b0894f2008604d172026c061aa7f69092168f7cb38c5675b9956e9c25ca2cd1c");
            query.setString(13,"cfe9b4631f84ec62e2deac2339559c2cd3b6c20535af2f9fa08f4d40e1ad6bde");
            query.setString(12,"634829c1ddccd33e1f51475c6444ccc537b1eac1da5d15e3e96c5b9d2fc666fe");
            try(var rows=query.executeQuery()){if(!rows.next()||!rows.getBoolean(1))throw new IllegalStateException("Additive core inspection installation required");}
        }
    }
}
