package com.saaserp.erp.config;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import java.sql.SQLException;

/** Separate scoped control history avoids ordering a normal V50 ahead of inactive V49. */
public final class CoreSchemaMigrations {
    private CoreSchemaMigrations() { }
    public static Flyway migration(DataSource source) {
        return Flyway.configure().dataSource(source).locations("classpath:db/core-control")
                .schemas("platform").defaultSchema("platform").table("erp_core_schema_history")
                .createSchemas(false).baselineOnMigrate(false).baselineVersion("0")
                .baselineDescription("Verified ERP core control").cleanDisabled(true)
                .outOfOrder(false).validateOnMigrate(true).failOnMissingLocations(true).load();
    }

    public static void run(DataSource source) throws SQLException {
        verifySource();
        try (var connection=source.getConnection();var query=connection.createStatement()) {
            query.setQueryTimeout(2);
            try(var rows=query.executeQuery("SELECT current_user=session_user AND current_user='hich_migrator_'||CASE current_database() WHEN 'hich_erp' THEN 'dev' WHEN 'hich_erp_test' THEN 'test' END, EXISTS(SELECT FROM platform.flyway_schema_history WHERE version='48' AND success), EXISTS(SELECT FROM billing.flyway_schema_history WHERE version='35' AND success), to_regclass('platform.erp_core_schema_history') IS NOT NULL")) {
                if(!rows.next()||!rows.getBoolean(1)||!rows.getBoolean(2)||!rows.getBoolean(3))throw new SQLException("ERP core prerequisites rejected");
                if(!rows.getBoolean(4)) {
                    try(var objects=connection.createStatement();var state=objects.executeQuery("SELECT to_regclass('platform.erp_core_feature_bindings') IS NULL AND to_regclass('platform.erp_core_readiness') IS NULL AND to_regprocedure('platform.authorize_erp_core_operation(text,text)') IS NULL")) {
                        if(!state.next()||!state.getBoolean(1))throw new SQLException("Unhistoried ERP core objects rejected");
                    }
                    migration(source).baseline();
                }
            }
        }
        var flyway=migration(source);
        flyway.migrate();flyway.validate();
        if(flyway.info().pending().length!=0)throw new SQLException("ERP core control migrations pending");
        verify(flyway.info().all(),"hich_migrator_"+(database(source).equals("hich_erp_test")?"test":"dev"));
    }

    static void verify(org.flywaydb.core.api.MigrationInfo[] history,String migrator) {
        boolean baseline=false;int sql=0;
        for(var entry:history) {
            String version=entry.getVersion()==null?"":entry.getVersion().getVersion();
            if(!migrator.equals(entry.getInstalledBy()))throw new IllegalStateException("Core history installer rejected");
            if(entry.getState()==org.flywaydb.core.api.MigrationState.BASELINE&&version.equals("0")
                    &&"Verified ERP core control".equals(entry.getDescription())&&entry.getChecksum()==null&&!baseline)baseline=true;
            else if(entry.getState()==org.flywaydb.core.api.MigrationState.SUCCESS&&java.util.Set.of("1","2").contains(version)
                    &&baseline&&sql==Integer.parseInt(version)-1
                    &&java.util.Map.of("1","V1__erp_core_control.sql","2","V2__independent_core_upgrades.sql").getOrDefault(version,"").equals(entry.getScript()))sql++;
            else throw new IllegalStateException("Core migration history rejected");
        }
        if(!baseline||sql!=2)throw new IllegalStateException("Core migration history incomplete");
    }

    private static void verifySource() {
        try {
            var resources=new org.springframework.core.io.support.PathMatchingResourcePatternResolver().getResources("classpath*:db/core-control/*");
            var approved=java.util.Map.of("V1__erp_core_control.sql","d82ab9a2b79556e2ba0f2c88907ec99ec474164a7131acdda71f2e24fd641736", "V2__independent_core_upgrades.sql","9cef1136e8d24aef7c3052f1039b9e65251d6997ab21dada19fbabb8b98a7d2c");
            if(resources.length!=approved.size())throw new IllegalStateException();
            var seen=new java.util.HashSet<String>();
            for(var resource:resources) {
                if(!seen.add(resource.getFilename()))throw new IllegalStateException();
                try(var input=resource.getInputStream()) {
                    String hash=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(input.readAllBytes()));
                    if(!hash.equals(approved.get(resource.getFilename())))throw new IllegalStateException();
                }
            }
        }catch(Exception failure){throw new IllegalStateException("ERP core control source rejected");}
    }

    private static String database(DataSource source)throws SQLException {
        try(var connection=source.getConnection();var query=connection.createStatement();var rows=query.executeQuery("SELECT current_database()")) {
            if(!rows.next())throw new SQLException("ERP core database rejected");return rows.getString(1);
        }
    }
}
