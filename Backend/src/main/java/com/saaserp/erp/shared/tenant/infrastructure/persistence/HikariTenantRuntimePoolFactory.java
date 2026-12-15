package com.saaserp.erp.shared.tenant.infrastructure.persistence;

import java.io.PrintWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.time.Duration;
import java.util.Arrays;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;
import javax.sql.DataSource;
import com.zaxxer.hikari.*;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.TenantSchemaIdentifier;
import com.saaserp.erp.shared.tenant.infrastructure.credential.TenantCredentialCipher;
import com.saaserp.erp.shared.tenant.infrastructure.pool.*;

/** Runtime-only lazy pools. Plaintext never enters Hikari configuration or its diagnostics. */
public final class HikariTenantRuntimePoolFactory implements TenantRuntimePool.Factory {
    @FunctionalInterface public interface Connector { Connection open(CredentialBinding binding,char[] password)throws SQLException; }
    private final TenantCredentialCipher cipher;
    private final Connector connector;
    private final int maximum;
    public HikariTenantRuntimePoolFactory(TenantCredentialCipher cipher,Connector connector){
        this(cipher,connector,8);
    }
    /** The lower setting is used only by the attested pre-install TEST memory harness. */
    public HikariTenantRuntimePoolFactory(TenantCredentialCipher cipher,Connector connector,int maximum){
        if(maximum!=2&&maximum!=8)throw new IllegalArgumentException("Approved physical policy required");
        if(cipher.purpose()!=CredentialBinding.Purpose.RUNTIME)throw new IllegalArgumentException("Runtime key authority required");
        this.cipher=cipher;this.connector=Objects.requireNonNull(connector);this.maximum=maximum;
    }
    /** Authenticated TLS only. Alternate test connectors must be explicitly injected by trusted tests. */
    public static Connector verifiedPostgres(String host,int port,String rootCertificate){
        if(host==null||!host.matches("[a-zA-Z0-9.-]{1,253}")||port<1||port>65535||rootCertificate==null||!rootCertificate.startsWith("/"))throw new IllegalArgumentException("Invalid PostgreSQL TLS endpoint");
        return (binding,password)->{
            Properties properties=new Properties();properties.setProperty("user",binding.login());
            properties.setProperty("password",new String(password));properties.setProperty("sslmode","verify-full");properties.setProperty("sslrootcert",rootCertificate);
            properties.setProperty("connectTimeout","1");properties.setProperty("socketTimeout","2");properties.setProperty("loginTimeout","2");properties.setProperty("ApplicationName","hich-tenant-runtime");
            try{return DriverManager.getConnection("jdbc:postgresql://"+host+":"+port+"/"+binding.database(),properties);}
            catch(SQLException failure){throw rejected();}finally{properties.remove("password");}
        };
    }
    @Override public TenantRuntimePool create(EncryptedCredential credential,TenantConnectionAdmission.Generation admission){
        if(credential.binding().purpose()!=CredentialBinding.Purpose.RUNTIME)throw new IllegalArgumentException("Runtime credential required");
        return new Pool(credential,admission);
    }
    private final class Pool implements TenantRuntimePool {
        private final HikariDataSource pool;
        private final CredentialBinding binding;
        private final AtomicInteger physical=new AtomicInteger();
        private final AtomicBoolean retired=new AtomicBoolean();
        private final java.util.concurrent.ConcurrentMap<Integer,TenantConnectionAdmission.Physical> physicalPermits=new java.util.concurrent.ConcurrentHashMap<>();
        Pool(EncryptedCredential credential,TenantConnectionAdmission.Generation admission){
            binding=credential.binding();var config=new HikariConfig();
            config.setMaximumPoolSize(maximum);config.setMinimumIdle(0);config.setConnectionTimeout(2000);config.setValidationTimeout(500);config.setInitializationFailTimeout(-1);
            config.setPoolName("tenant-runtime-"+binding.tenant()+"-g"+binding.generation());
            config.setDataSource(new DataSource(){
                @Override public Connection getConnection()throws SQLException{
                    if(retired.get())throw rejected();TenantConnectionAdmission.Physical permit=null;Connection raw=null;
                    try{
                        try(CredentialSecret secret=cipher.open(credential,binding)){
                            char[] password=secret.copy();try{permit=admission.reservePhysical(Duration.ofSeconds(2));raw=connector.open(binding,password);}finally{Arrays.fill(password,'\0');}
                        }
                        verify(raw,binding);permit.bind(raw);
                        Connection underlying=raw;TenantConnectionAdmission.Physical held=permit;AtomicBoolean closed=new AtomicBoolean();
                        int backend=raw.unwrap(org.postgresql.PGConnection.class).getBackendPID();physical.incrementAndGet();physicalPermits.put(backend,held);
                        return (Connection)Proxy.newProxyInstance(Connection.class.getClassLoader(),new Class<?>[]{Connection.class},(proxy,method,args)->{
                            if((method.getName().equals("close")&&method.getParameterCount()==0)||method.getName().equals("abort")){
                                if(closed.compareAndSet(false,true)){
                                    SQLException failure=null;
                                    try{if(method.getName().equals("abort"))underlying.abort((java.util.concurrent.Executor)args[0]);else underlying.close();}
                                    catch(Exception unavailable){failure=rejected();}
                                    physicalPermits.remove(backend,held);physical.decrementAndGet();
                                    try{held.releaseAfterClose();}catch(Exception cleanup){if(failure==null)failure=rejected();else failure.addSuppressed(rejected());}
                                    if(failure!=null)throw failure;
                                }
                                return null;
                            }
                            if(method.getName().equals("toString"))return "TenantPhysicalConnection[REDACTED]";
                            try{return method.invoke(underlying,args);}catch(InvocationTargetException failure){throw failure.getCause();}
                        });
                    }catch(Exception failure){
                        if(raw!=null)try{raw.close();}catch(SQLException ignored){}
                        if(permit!=null)try{permit.releaseAfterClose();}catch(Exception ignored){/* Retain unconfirmed capacity. */}
                        throw rejected();
                    }
                }
                @Override public Connection getConnection(String user,String password)throws SQLException{throw rejected();}
                @Override public PrintWriter getLogWriter(){return null;}
                @Override public void setLogWriter(PrintWriter writer)throws SQLException{throw rejected();}
                @Override public int getLoginTimeout(){return 2;}
                @Override public void setLoginTimeout(int seconds)throws SQLException{throw rejected();}
                @Override public Logger getParentLogger(){return Logger.getLogger("tenant-runtime");}
                @Override public <T>T unwrap(Class<T> type)throws SQLException{throw rejected();}
                @Override public boolean isWrapperFor(Class<?> type){return false;}
            });
            pool=new HikariDataSource(config);
        }
        @Override public Connection acquire()throws SQLException{
            if(retired.get())throw rejected();Connection connection=pool.getConnection();
            try{
                verify(connection,binding);PostgresSessionState.reset(connection,pool);
                String schema=TenantSchemaIdentifier.from(binding.tenant()).value();
                try(var query=connection.prepareStatement("SELECT pg_catalog.set_config('search_path',?,false)")){query.setQueryTimeout(1);query.setString(1,schema+", pg_catalog, pg_temp");query.execute();}
                verify(connection,binding);if(retired.get())throw rejected();return connection;
            }catch(Exception failure){invalidate(connection);throw rejected();}
        }
        @Override public void release(Connection connection)throws SQLException{
            if(connection.isClosed())throw rejected();
            try{PostgresSessionState.requireIdle(connection);verify(connection,binding);PostgresSessionState.reset(connection,pool);connection.close();}
            catch(Exception failure){invalidate(connection);throw rejected();}
        }
        @Override public void invalidate(Connection connection){try{if(!connection.isClosed()){pool.evictConnection(connection);connection.close();}}catch(Exception ignored){pool.close();}}
        @Override public void retire(){if(retired.compareAndSet(false,true))pool.getHikariPoolMXBean().softEvictConnections();}
        @Override public boolean quiescent(){return physical.get()==0&&pool.getHikariPoolMXBean().getActiveConnections()==0&&pool.getHikariPoolMXBean().getThreadsAwaitingConnection()==0;}
        @Override public int reclaimIdle(int maximum){
            if(maximum<1||maximum>8||retired.get())return 0;
            var state=pool.getHikariPoolMXBean();
            if(state.getThreadsAwaitingConnection()!=0||state.getIdleConnections()==0)return 0;
            // Provider excludes new borrowers. Hikari may still race its housekeeper;
            // on uncertainty keep admission charged and let the next poll retry.
            try(var idle=pool.getConnection()){
                var permit=physicalPermits.get(idle.unwrap(org.postgresql.PGConnection.class).getBackendPID());
                if(permit==null||!permit.claimIdle())return 0;
                pool.evictConnection(idle);
                return 1; // Physical close retains its existing server-confirmation fence.
            }catch(Exception unavailable){return 0;}
        }
        @Override public void close(){retired.set(true);pool.close();}
    }
    private static void verify(Connection connection,CredentialBinding binding)throws SQLException{
        try(var q=connection.prepareStatement("""
                SELECT current_user=session_user AND session_user=? AND current_database()=?
                    AND NOT r.rolsuper AND NOT r.rolcreatedb AND NOT r.rolcreaterole
                    AND NOT r.rolreplication AND NOT r.rolbypassrls AND NOT r.rolinherit
                    AND NOT EXISTS(SELECT FROM pg_catalog.pg_auth_members WHERE member=r.oid)
                    AND NOT pg_catalog.has_database_privilege(current_user,current_database(),'CREATE')
                    AND NOT pg_catalog.has_database_privilege(current_user,current_database(),'TEMP')
                    AND pg_catalog.has_schema_privilege(current_user,?,'USAGE')
                    AND NOT pg_catalog.has_schema_privilege(current_user,?,'CREATE')
                    AND NOT pg_catalog.has_schema_privilege(current_user,'platform','USAGE')
                    AND NOT pg_catalog.has_schema_privilege(current_user,'billing','USAGE')
                    AND NOT pg_catalog.has_schema_privilege(current_user,'provisioning_security','USAGE')
                    AND NOT EXISTS(SELECT FROM pg_catalog.pg_namespace n
                        WHERE n.nspname NOT IN ('pg_catalog','information_schema',?,'tenant_admission')
                          AND n.nspname !~ '^pg_' AND (pg_catalog.has_schema_privilege(current_user,n.oid,'USAGE')
                            OR pg_catalog.has_schema_privilege(current_user,n.oid,'CREATE')))
                    AND NOT pg_catalog.has_schema_privilege(current_user,'tenant_admission','CREATE')
                FROM pg_catalog.pg_roles r WHERE r.rolname=current_user
                """)){
            q.setQueryTimeout(1);q.setString(1,binding.login());q.setString(2,binding.database());String schema=TenantSchemaIdentifier.from(binding.tenant()).value();q.setString(3,schema);q.setString(4,schema);q.setString(5,schema);
            try(var r=q.executeQuery()){if(!r.next()||!r.getBoolean(1))throw rejected();}
        }
    }
    private static SQLException rejected(){return new SQLException("Tenant runtime connection rejected");}
}
