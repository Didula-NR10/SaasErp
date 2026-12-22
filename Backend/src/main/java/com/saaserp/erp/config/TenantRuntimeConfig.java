package com.saaserp.erp.config;

import java.nio.file.Path;
import java.time.Clock;
import java.util.UUID;
import com.zaxxer.hikari.*;
import com.saaserp.erp.platform.identity.application.IdentityRepository;
import com.saaserp.erp.platform.tenancy.application.TenantResourceQueries;
import com.saaserp.erp.platform.tenancy.infrastructure.*;
import com.saaserp.erp.shared.tenant.application.credential.CredentialBinding;
import com.saaserp.erp.shared.tenant.infrastructure.credential.*;
import com.saaserp.erp.shared.tenant.infrastructure.persistence.HikariTenantRuntimePoolFactory;
import com.saaserp.erp.shared.tenant.infrastructure.pool.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;

/** Runtime-only graph. The Hibernate tenant SPI is deliberately kept inside the resource service. */
@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name="app.tenant-runtime.enabled",havingValue="true")
public class TenantRuntimeConfig {
    @Bean @ConditionalOnProperty(name="app.tenant-core.enabled",havingValue="true")
    com.saaserp.erp.shared.tenant.infrastructure.persistence.JdbcTenantTransaction tenantTransaction() {
        return new com.saaserp.erp.shared.tenant.infrastructure.persistence.JdbcTenantTransaction();
    }
    @Bean @ConditionalOnProperty(name="app.tenant-core.enabled",havingValue="true")
    com.saaserp.erp.shared.tenant.application.TenantUnitOfWork tenantUnitOfWork(TenantResourceQueries queries,
            com.saaserp.erp.shared.tenant.infrastructure.persistence.JdbcTenantTransaction transactions) {
        if(!(queries instanceof JdbcTenantResourceQueries jdbc))throw new IllegalStateException("Fenced tenant graph required");
        return new JdbcTenantUnitOfWork(jdbc,transactions,()->{
            var authentication=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
            return authentication!=null&&authentication.isAuthenticated()&&authentication.getPrincipal() instanceof com.saaserp.erp.platform.identity.domain.SessionGrant grant?grant:null;
        });
    }
    @Bean(destroyMethod="close") TenantResourceQueries tenantResourceQueries(IdentityRepository identities,
            @Value("${spring.datasource.url}") String url,@Value("${spring.datasource.username}") String user,
            @Value("${spring.datasource.password}") String password,@Value("${app.tenant-runtime.key-file}") String keyFile,
            @Value("${app.tenant-runtime.host}") String host,@Value("${app.tenant-runtime.port:5432}") int port,
            @Value("${app.tenant-runtime.ca-file}") String certificate,@Value("${app.tenant-runtime.instance-id}") UUID instance,
            @Value("${app.tenant-runtime.expansion-approved:false}") boolean expanded) throws Exception {
        var props=org.postgresql.Driver.parseURL(url,new java.util.Properties());
        if(props==null||!"verify-full".equals(props.getProperty("sslmode"))||props.containsKey("sslfactory")||props.containsKey("sslhostnameverifier")||props.containsKey("user")||props.containsKey("password"))throw new IllegalStateException("Verified runtime control transport required");
        if(!host.equals(props.getProperty("PGHOST"))||!Integer.toString(port).equals(props.getProperty("PGPORT")))throw new IllegalStateException("One runtime database endpoint required");
        String database=props.getProperty("PGDBNAME");
        if(!user.equals("hich_runtime_"+("hich_erp_test".equals(database)?"test":"dev"))||!java.util.Set.of("hich_erp","hich_erp_test").contains(database))throw new IllegalStateException("Runtime identity required");
        var material=new FileCredentialMaterial(Path.of(keyFile),database,CredentialBinding.Purpose.RUNTIME);
        var cfg=new HikariConfig();cfg.setJdbcUrl(url);cfg.setUsername(user);cfg.setPassword(password);
        if(expanded)cfg.setMaximumPoolSize(2);else cfg.setMaximumPoolSize(1);cfg.setMinimumIdle(0);cfg.setConnectionTimeout(1000);cfg.setValidationTimeout(500);cfg.setInitializationFailTimeout(-1);
        cfg.addDataSourceProperty("connectTimeout","1");cfg.addDataSourceProperty("socketTimeout","2");
        var control=new HikariDataSource(cfg);
        try {
            verifyInstalledPolicy(control,expanded);
            var admission=expanded?new JdbcTenantConnectionAdmission(control,instance,8,0,2):new JdbcTenantConnectionAdmission(control,instance,8,0,1);
            var cipher=new TenantCredentialCipher(new JdbcCredentialKeys(database,CredentialBinding.Purpose.RUNTIME,material,control),Clock.systemUTC());
            var fence=new JdbcTenantOperationFence(control,identities);
            var authority=new FencedRuntimeCredentialAuthority(fence,new JdbcRuntimeCredentialRepository(control,database),cipher);
            var connector=HikariTenantRuntimePoolFactory.verifiedPostgres(host,port,certificate);
            var provider=new BoundedTenantConnectionProvider(authority,admission,new HikariTenantRuntimePoolFactory(cipher,connector,expanded?8:2));
            return new JdbcTenantResourceQueries(provider,fence,control);
        }catch(Exception failed){control.close();throw new IllegalStateException("Tenant runtime authority unavailable");}
    }
    static void verifyInstalledPolicy(javax.sql.DataSource control,boolean expanded)throws java.sql.SQLException {
        try(var c=control.getConnection();var q=c.createStatement();var r=q.executeQuery("SELECT to_regprocedure('platform.next_tenant_idle_reclaim(uuid)') IS NOT NULL")){
            if(!r.next()||r.getBoolean(1)!=expanded)throw new IllegalStateException("Runtime policy does not match installed migration");
        }
    }

}
