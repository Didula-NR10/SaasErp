package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.nio.file.Path;
import java.sql.*;
import java.util.*;
import com.zaxxer.hikari.*;
import com.saaserp.erp.platform.tenancy.application.TenantProvisioningWorker;
import com.saaserp.erp.platform.tenancy.infrastructure.JdbcTenantProvisioningStore;
import com.saaserp.erp.shared.tenant.application.credential.CredentialBinding;

/** Isolated native transport harness only; absent from the production artifact. No administrator or migrator secret. */
public final class Phase07WorkerProcess {
    public static void main(String[] args)throws Exception {
        FileCredentialMaterial.requireExecutionUid(10003);
        if(args.length!=1||System.getenv().keySet().stream().anyMatch(k->!Set.of("PATH","JAVA_HOME","LANG").contains(k)))throw new IllegalStateException("Worker environment rejected");
        var p=FileCredentialMaterial.readPrivateProperties(Path.of(args[0]));
        if(!p.keySet().equals(Set.of("url","cluster","address","consumerPassword","issuerPassword","runtimeKeys","migrationKeys","ingressGate")))throw new IllegalStateException("Worker private input rejected");
        var url=org.postgresql.Driver.parseURL(p.get("url"),new Properties());
        if(url==null||!"hich_erp_test".equals(url.getProperty("PGDBNAME"))||!Set.of("localhost","saas2-sonar-verification-db").contains(url.getProperty("PGHOST")))throw new IllegalStateException("Isolated worker database rejected");
        var ingressGate=Path.of(p.get("ingressGate"));
        var runtime=new FileCredentialMaterial(Path.of(p.get("runtimeKeys")),"hich_erp_test",CredentialBinding.Purpose.RUNTIME);
        var migration=new FileCredentialMaterial(Path.of(p.get("migrationKeys")),"hich_erp_test",CredentialBinding.Purpose.MIGRATION);
        if(runtime.sharesMaterial(migration))throw new IllegalStateException();
        try(var consumer=source(p.get("url"),"hich_provisioner_test",p.get("consumerPassword"),false);
            var issuer=source(p.get("url"),"hich_issuer_test",p.get("issuerPassword"),true);
            var store=new JdbcTenantProvisioningStore(consumer,issuer,runtime,migration,(binding,password)->{
                awaitIngress(ingressGate);
                var c=DriverManager.getConnection(p.get("url"),binding.login(),new String(password));try{verify(c,p);return c;}catch(SQLException rejected){c.close();throw rejected;}
            },c->verify(c,p),c->verify(c,p))) {
            var result=new TenantProvisioningWorker(store).runOnce();System.out.println("RESULT "+result);
            if(result!=TenantProvisioningWorker.Result.COMPLETED)throw new IllegalStateException("Native worker did not complete");
        }
    }
    private static void awaitIngress(Path gate)throws SQLException {
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
        try {
            while(!"GO".equals(java.nio.file.Files.readString(gate))) {
                if(System.nanoTime()>deadline)throw new SQLException("External ingress attestation timed out");
                Thread.sleep(10);
            }
        }catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new SQLException("External ingress attestation interrupted",interrupted);}
        catch(java.io.IOException unavailable){throw new SQLException("External ingress gate unavailable",unavailable);}
    }
    static void verify(Connection c,Map<String,String> p)throws SQLException {
        try(var q=c.prepareStatement("SELECT current_database()='hich_erp_test',current_setting('cluster_name')=?,host(inet_server_addr())=?,current_user=session_user")) {
            q.setString(1,p.get("cluster"));q.setString(2,p.get("address"));try(var r=q.executeQuery()){if(!r.next()||!r.getBoolean(1)||!r.getBoolean(2)||!r.getBoolean(3)||!r.getBoolean(4))throw new SQLException("Native worker endpoint rejected");}
        }
    }
    static HikariDataSource source(String url,String user,String password,boolean issuer) {
        var cfg=new HikariConfig();cfg.setJdbcUrl(url);cfg.setUsername(user);cfg.setPassword(password);cfg.setMaximumPoolSize(1);cfg.setMinimumIdle(0);cfg.setConnectionTimeout(1000);cfg.setValidationTimeout(500);cfg.setInitializationFailTimeout(-1);
        cfg.addDataSourceProperty("sslmode","disable");cfg.addDataSourceProperty("connectTimeout","1");cfg.addDataSourceProperty("socketTimeout","15");if(issuer)cfg.setConnectionInitSql(JdbcTenantProvisioningStore.ISSUER_INIT);return new HikariDataSource(cfg);
    }
}
