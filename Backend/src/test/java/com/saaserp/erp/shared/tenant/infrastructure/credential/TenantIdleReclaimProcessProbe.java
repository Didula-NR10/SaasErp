package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.io.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import com.zaxxer.hikari.*;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.*;
import com.saaserp.erp.shared.tenant.infrastructure.pool.*;

/** Separate runtime-only JVM. A one-use synthetic tenant password travels over stdin. */
public final class TenantIdleReclaimProcessProbe {
    public static void main(String[] args)throws Exception {
        if(args.length!=6||System.getenv().keySet().stream().anyMatch(k->k.contains("MIGRATION")||k.contains("ISSUER")||k.contains("FIXTURE")))throw new IllegalArgumentException();
        var config=new HikariConfig();
        String url="jdbc:postgresql://"+TenantCredentialDatabaseFixture.required("TEST_DB_HOST")+":"+TenantCredentialDatabaseFixture.required("TEST_DB_PORT")+"/hich_erp_test";
        config.setJdbcUrl(url);config.setUsername(TenantCredentialDatabaseFixture.required("TEST_DB_RUNTIME_USER"));config.setPassword(TenantCredentialDatabaseFixture.required("TEST_DB_RUNTIME_PASSWORD"));
        config.setMaximumPoolSize(1);config.setMinimumIdle(0);config.setConnectionTimeout(1000);config.setValidationTimeout(500);config.setInitializationFailTimeout(-1);
        config.addDataSourceProperty("connectTimeout","1");config.addDataSourceProperty("socketTimeout","2");
        try(var source=new HikariDataSource(config);var input=new BufferedReader(new InputStreamReader(System.in))){
            TenantCredentialDatabaseFixture.awaitVerifiedSetup(source,c->{try(var q=c.prepareStatement("SELECT current_database()='hich_erp_test' AND current_setting('cluster_name')=? AND host(inet_server_addr())=? AND current_user=session_user")){q.setString(1,args[3]);q.setString(2,args[4]);try(var r=q.executeQuery()){if(!r.next()||!r.getBoolean(1))throw new SQLException("Pinned TEST identity rejected");}}});
            var admission=new JdbcTenantConnectionAdmission(source,UUID.fromString(args[0]),0,0,1);
            var binding=new CredentialBinding(TenantId.parse(args[1]),"hich_erp_test",CredentialBinding.Purpose.RUNTIME,Long.parseLong(args[2]),Instant.parse(args[5]));
            var generation=admission.reserveGeneration(binding,Duration.ofSeconds(2));
            String password=input.readLine();if(password==null||password.length()>256)throw new IllegalStateException();
            System.out.println("WAITING");System.out.flush();
            var physical=generation.reservePhysical(Duration.ofSeconds(2));
            try(var raw=DriverManager.getConnection(url,binding.login(),password)){
                password=null;physical.bind(raw);
                try(var q=raw.createStatement();var r=q.executeQuery("SELECT marker FROM "+TenantSchemaIdentifier.from(binding.tenant()).value()+".business_probe ORDER BY id LIMIT 1")){if(!r.next()||!"tenant-08".equals(r.getString(1)))throw new IllegalStateException();}
                System.out.println("ACQUIRED");System.out.flush();
                if(!"release".equals(input.readLine()))throw new IllegalStateException();
                boolean rejected=false;try{physical.releaseAfterClose();}catch(SQLException expected){rejected=true;}
                if(!rejected)throw new IllegalStateException("Live physical reservation was freed");
                System.out.println("LIVE_RELEASE_REJECTED");
            }
            physical.releaseAfterClose();
            if(!generation.releaseIfQuiescent())throw new IllegalStateException();
            System.out.println("PASS cross-process idle reclamation and confirmed closure");
        }
    }
}
