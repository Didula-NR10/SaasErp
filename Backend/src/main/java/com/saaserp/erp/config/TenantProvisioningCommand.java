package com.saaserp.erp.config;

import java.nio.file.*;
import java.util.*;
import com.zaxxer.hikari.*;
import com.saaserp.erp.platform.tenancy.application.TenantProvisioningWorker;
import com.saaserp.erp.platform.tenancy.infrastructure.JdbcTenantProvisioningStore;
import com.saaserp.erp.shared.tenant.application.credential.CredentialBinding;
import com.saaserp.erp.shared.tenant.infrastructure.credential.FileCredentialMaterial;
import com.saaserp.erp.shared.tenant.infrastructure.persistence.HikariTenantRuntimePoolFactory;

/** Separate non-HTTP entrypoint. Production activation and credential delivery remain explicit operator actions. */
public final class TenantProvisioningCommand {
    private TenantProvisioningCommand() { }
    public static void main(String[] args) {
        try {
            execute(args,Path.of(Objects.requireNonNull(System.getenv("PROVISIONER_CONFIG"))),Thread::sleep);
        }catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
        catch(Exception rejected){System.err.println("Provisioning execution rejected; privileged diagnostics suppressed");System.exit(1);}
    }
    @FunctionalInterface interface Sleeper { void sleep(long milliseconds) throws InterruptedException; }
    static void execute(String[] args,Path configuration,Sleeper sleeper) throws Exception {
            if(args.length!=1||!Set.of("--once","--loop").contains(args[0])||FileCredentialMaterial.effectiveUid()!=10003)throw new IllegalStateException();
            FileCredentialMaterial.requireExecutionUid(10003);
            var values=FileCredentialMaterial.readPrivateProperties(configuration);
            var expected=new HashSet<>(Set.of("database","jdbcUrl","consumerPassword","issuerPassword","runtimeKeys","migrationKeys","host","port","caFile"));
            if(values.containsKey("coreEnabled"))expected.add("coreEnabled");
            if(!values.keySet().equals(expected)||!Set.of("true","false").contains(values.getOrDefault("coreEnabled","false")))throw new IllegalStateException();
            String database=values.get("database"),host=values.get("host");int port=Integer.parseInt(values.get("port"));
            if(!Set.of("hich_erp","hich_erp_test").contains(database)||!host.matches("[A-Za-z0-9.-]{1,253}")||port<1||port>65535)throw new IllegalStateException();
            var pg=org.postgresql.Driver.parseURL(values.get("jdbcUrl"),new Properties());
            if(pg==null||!"verify-full".equals(pg.getProperty("sslmode"))||pg.containsKey("sslfactory")||pg.containsKey("sslhostnameverifier")
                    ||pg.containsKey("user")||pg.containsKey("password")||!database.equals(pg.getProperty("PGDBNAME"))||!host.equals(pg.getProperty("PGHOST"))||!Integer.toString(port).equals(pg.getProperty("PGPORT")))throw new IllegalStateException();
            var runtime=new FileCredentialMaterial(Path.of(values.get("runtimeKeys")),database,CredentialBinding.Purpose.RUNTIME);
            var migration=new FileCredentialMaterial(Path.of(values.get("migrationKeys")),database,CredentialBinding.Purpose.MIGRATION);
            if(runtime.sharesMaterial(migration))throw new IllegalStateException();
            String suffix=database.equals("hich_erp_test")?"test":"dev";
            var connector=HikariTenantRuntimePoolFactory.verifiedPostgres(host,port,values.get("caFile"));
            boolean loop=args[0].equals("--loop");
            do {
                try(var consumer=source(values.get("jdbcUrl"),"hich_provisioner_"+suffix,values.get("consumerPassword"),false);
                    var issuer=source(values.get("jdbcUrl"),"hich_issuer_"+suffix,values.get("issuerPassword"),true);
                    var store=new JdbcTenantProvisioningStore(consumer,issuer,runtime,migration,connector::open,Boolean.parseBoolean(values.getOrDefault("coreEnabled","false")))) {
                    var worker=new TenantProvisioningWorker(store);
                    do {
                        var result=worker.runOnce();
                        if(Boolean.parseBoolean(values.getOrDefault("coreEnabled","false"))
                                &&(result==TenantProvisioningWorker.Result.IDLE||result==TenantProvisioningWorker.Result.RETRY)) {
                            var upgraded=new com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeWorker(store).runOnce();
                            if(upgraded!=com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeWorker.Result.IDLE){
                                if(!loop){System.out.println(upgraded);if(upgraded==com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeWorker.Result.BLOCKED)throw new IllegalStateException();return;}
                                if(upgraded==com.saaserp.erp.platform.tenancy.application.TenantCoreUpgradeWorker.Result.BLOCKED)break;
                            }
                        }
                        if(!loop){System.out.println(result);if(result==TenantProvisioningWorker.Result.BLOCKED)throw new IllegalStateException();return;}
                        if(result==TenantProvisioningWorker.Result.BLOCKED)break;
                        if(result==TenantProvisioningWorker.Result.IDLE)sleeper.sleep(1000);
                    }while(!Thread.currentThread().isInterrupted());
                }catch(InterruptedException interrupted){Thread.currentThread().interrupt();return;}
                catch(RuntimeException unavailable){if(!loop)throw unavailable;System.err.println("Provisioning unavailable; authoritative recovery required before retry");}
                if(loop)sleeper.sleep(1000);
            }while(loop&&!Thread.currentThread().isInterrupted());
    }
    private static HikariDataSource source(String url,String user,String password,boolean issuer) {
        if(password==null||password.length()<32||password.length()>1024)throw new IllegalStateException();
        var config=new HikariConfig();config.setJdbcUrl(url);config.setUsername(user);config.setPassword(password);
        config.setMaximumPoolSize(1);config.setMinimumIdle(0);config.setConnectionTimeout(1000);config.setValidationTimeout(500);config.setInitializationFailTimeout(-1);
        if(issuer)config.setConnectionInitSql(JdbcTenantProvisioningStore.ISSUER_INIT);
        config.addDataSourceProperty("connectTimeout","1");config.addDataSourceProperty("socketTimeout","15");return new HikariDataSource(config);
    }
}
