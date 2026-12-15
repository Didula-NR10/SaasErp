package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.time.*;
import java.util.*;
import com.zaxxer.hikari.*;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.TenantId;
import com.saaserp.erp.shared.tenant.infrastructure.pool.JdbcTenantConnectionAdmission;
import com.saaserp.erp.shared.tenant.infrastructure.pool.TenantConnectionAdmission;

/** Test-only second JVM. Receives runtime authority only; no issuer/migration/key material. */
public final class TenantAdmissionProcessProbe {
    public static void main(String[] args){
        String check="configuration";
        try{
            if(args.length!=5||System.getenv().keySet().stream().anyMatch(k->k.contains("MIGRATION")||k.contains("ISSUER")||k.contains("FIXTURE")))throw new Exception();
            String host=TenantCredentialDatabaseFixture.required("TEST_DB_HOST");
            if(!host.equals("saas2-sonar-verification-db")&&!host.equals("localhost"))throw new Exception();
            UUID instance=UUID.fromString(args[0]);
            var config=new HikariConfig();config.setJdbcUrl("jdbc:postgresql://"+host+":"+TenantCredentialDatabaseFixture.required("TEST_DB_PORT")+"/hich_erp_test");
            config.setUsername(TenantCredentialDatabaseFixture.required("TEST_DB_RUNTIME_USER"));config.setPassword(TenantCredentialDatabaseFixture.required("TEST_DB_RUNTIME_PASSWORD"));
            config.setMaximumPoolSize(1);config.setMinimumIdle(0);config.setConnectionTimeout(1000);config.setValidationTimeout(500);config.setInitializationFailTimeout(-1);
            config.addDataSourceProperty("ApplicationName","hich-credential-control-"+instance);config.addDataSourceProperty("connectTimeout","1");config.addDataSourceProperty("socketTimeout","2");
            List<TenantConnectionAdmission.Queue> queue=new ArrayList<>();
            check="isolated-connection-and-identity";
            try(var source=new HikariDataSource(config)){
                TenantCredentialDatabaseFixture.awaitVerifiedSetup(source,c->{
                    try(var q=c.prepareStatement("SELECT current_database()='hich_erp_test' AND current_setting('cluster_name')=? AND host(inet_server_addr())=? AND current_user=session_user")){
                        q.setQueryTimeout(1);q.setString(1,args[3]);q.setString(2,args[4]);try(var r=q.executeQuery()){if(!r.next()||!r.getBoolean(1))throw new java.sql.SQLException("Isolated identity rejected");}
                    }
                });
                check="process-budget-registration";
                var coordinator=new JdbcTenantConnectionAdmission(source,instance,4,2,1);
                check="generation-reservation";
                var generation=coordinator.reserveGeneration(new CredentialBinding(TenantId.parse(args[1]),"hich_erp_test",CredentialBinding.Purpose.RUNTIME,Long.parseLong(args[2]),Instant.now().plusSeconds(60)),Duration.ofSeconds(2));
                check="physical-capacity-denial";
                boolean blocked=false;
                try{generation.reservePhysical(Duration.ofMillis(150));}catch(java.sql.SQLException expected){blocked=true;}
                if(!blocked)throw new Exception();
                try{
                    check="queue-32-reservations";
                    for(int i=0;i<32;i++)queue.add(coordinator.enterQueue(Duration.ofSeconds(2)));
                    check="queue-capacity-denial";
                    blocked=false;try{coordinator.enterQueue(Duration.ofMillis(150));}catch(java.sql.SQLException expected){blocked=true;}
                    if(!blocked)throw new Exception();
                }finally{for(var token:queue)try{token.close();}catch(Exception failure){check="queue-cleanup";throw failure;}}
                check="generation-quiescence";
                if(!generation.releaseIfQuiescent())throw new Exception();
            }
            System.out.println("PASS cross-process company physical limit and global queue limit");
        }catch(Exception failure){String state=failure instanceof java.sql.SQLException sql?sql.getSQLState():null;System.err.println("FAIL child check="+check+" exception="+failure.getClass().getSimpleName()+" sqlState="+(state!=null&&state.matches("[A-Z0-9]{5}")?state:"unavailable"));System.exit(1);}
    }
}
