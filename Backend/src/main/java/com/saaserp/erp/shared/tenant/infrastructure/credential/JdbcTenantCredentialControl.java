package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.sql.*;
import java.time.Duration;
import java.util.*;
import javax.sql.DataSource;
import com.zaxxer.hikari.HikariDataSource;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.TenantId;

/** Privileged non-HTTP assembly only. No issuer/migration authority in the runtime pool graph. */
public final class JdbcTenantCredentialControl {
    public enum State { APPROVED, STAGED, ACTIVE, DRAINING, REVOKING, REVOKED }
    @FunctionalInterface public interface AuthenticatedTransport { void verify(Connection connection) throws SQLException; }
    private final DataSource issuer;
    private final AuthenticatedTransport transport;
    private long operationDeadline=Long.MAX_VALUE;
    public JdbcTenantCredentialControl(DataSource issuer){this(issuer,connection->requireVerifiedTls(issuer,connection));}
    /** Explicit transport attestation supports operator adapters and separately pinned isolated test transports. */
    public JdbcTenantCredentialControl(DataSource issuer,AuthenticatedTransport transport){
        if(!(issuer instanceof HikariDataSource bounded)||bounded.getMaximumPoolSize()<1||bounded.getMaximumPoolSize()>2
                ||bounded.getMinimumIdle()!=0||bounded.getConnectionTimeout()<250||bounded.getConnectionTimeout()>2000)throw new IllegalArgumentException("Bounded issuer datasource required");
        this.issuer=issuer;this.transport=Objects.requireNonNull(transport);
    }
    public JdbcTenantCredentialControl boundedUntil(long deadline) {
        var bounded=new JdbcTenantCredentialControl(issuer,transport);
        bounded.operationDeadline=Math.min(operationDeadline,deadline);return bounded;
    }
    public State stage(UUID job,TenantCredentialIssuer.Issued issued){
        long deadline=deadline(15);
        if(issued==null||!binding(job,deadline).equals(issued.envelope().binding()))throw rejected();
        return execute(job,"STAGE",issued,deadline);
    }
    public State activate(UUID job){return execute(job,"ACTIVATE",null,deadline(15));}
    public State disable(UUID job){return execute(job,"DISABLE",null,deadline(15));}
    /** Disable must commit before quiescence, while both phases share one operation deadline. */
    public State revoke(UUID job){
        long deadline=deadline(15);State disabled=execute(job,"DISABLE",null,deadline);
        return disabled==State.REVOKED?disabled:execute(job,"QUIESCE",null,deadline);
    }
    public CredentialBinding binding(UUID job){return binding(job,deadline(2));}
    private CredentialBinding binding(UUID job,long deadline){
        try(var c=open(deadline);var q=c.prepareStatement("SELECT * FROM provisioning_security.credential_job_binding(?)")){
            q.setQueryTimeout(seconds(deadline));q.setObject(1,job);
            try(var r=q.executeQuery()){
                if(!r.next())throw new SQLException();
                return new CredentialBinding(new TenantId(r.getObject("company_id",UUID.class)),c.getCatalog(),CredentialBinding.Purpose.valueOf(r.getString("purpose")),r.getLong("generation"),r.getTimestamp("expires_at").toInstant());
            }
        }catch(Exception failure){throw rejected();}
    }
    public State state(UUID job){
        long deadline=deadline(2);
        try(var c=open(deadline);var q=c.prepareStatement("SELECT provisioning_security.credential_job_state(?)")){
            q.setQueryTimeout(seconds(deadline));q.setObject(1,job);try(var r=q.executeQuery()){if(!r.next())throw new SQLException();return State.valueOf(r.getString(1));}
        }catch(Exception failure){throw rejected();}
    }
    private State execute(UUID job,String action,TenantCredentialIssuer.Issued issued,long deadline){
        try(var c=open(deadline)){
            try(var timeout=c.createStatement()){timeout.execute("SET statement_timeout='"+milliseconds(deadline)+"ms'");}
            try(var q=c.prepareStatement("SELECT provisioning_security.manage_tenant_credential(?,?,?,?,?,?)")){
                q.setQueryTimeout(seconds(deadline));q.setObject(1,Objects.requireNonNull(job));q.setString(2,action);
                if(issued==null){q.setNull(3,Types.VARCHAR);q.setNull(4,Types.VARCHAR);q.setNull(5,Types.BINARY);q.setNull(6,Types.BINARY);}
                else{EncryptedCredential e=issued.envelope();q.setString(3,issued.verifierForDatabase());q.setString(4,e.keyVersion());q.setBytes(5,e.nonce());q.setBytes(6,e.ciphertext());}
                try(var r=q.executeQuery()){if(!r.next())throw new SQLException();return State.valueOf(r.getString(1));}
            }
        }catch(Exception failure){throw rejected();}
    }
    private Connection open(long deadline)throws SQLException{
        Connection c=issuer.getConnection();
        try{if(!c.getAutoCommit())throw new SQLException();c.setNetworkTimeout(Runnable::run,milliseconds(deadline));transport.verify(c);milliseconds(deadline);return c;}
        catch(Exception failure){try{c.close();}catch(SQLException ignored){}throw new SQLException("Credential control transport rejected");}
    }
    private static void requireVerifiedTls(DataSource source,Connection connection)throws SQLException{
        if(!(source instanceof HikariDataSource hikari))throw new SQLException();
        Properties properties=hikari.getDataSourceProperties();String url=hikari.getJdbcUrl();
        Properties effective=url==null?properties:org.postgresql.Driver.parseURL(url,properties);
        if(effective==null||!"verify-full".equals(effective.getProperty("sslmode"))
                ||effective.containsKey("sslfactory")||effective.containsKey("sslhostnameverifier")
                ||properties.containsKey("sslfactory")||properties.containsKey("sslhostnameverifier"))throw new SQLException();
        try(var q=connection.createStatement();var r=q.executeQuery("SELECT ssl FROM pg_stat_ssl WHERE pid=pg_backend_pid()")){if(!r.next()||!r.getBoolean(1))throw new SQLException();}
    }
    private long deadline(int seconds){return Math.min(operationDeadline,System.nanoTime()+Duration.ofSeconds(seconds).toNanos());}
    private static int milliseconds(long deadline)throws SQLException{long left=deadline-System.nanoTime();if(left<=0)throw new SQLException();return (int)Math.max(1,left/1_000_000);}
    private static int seconds(long deadline)throws SQLException{return Math.max(1,(milliseconds(deadline)+999)/1000);}
    private static IllegalStateException rejected(){return new IllegalStateException("Credential control rejected; reconcile authoritative state before retry");}
    @Override public String toString(){return "JdbcTenantCredentialControl[REDACTED]";}
}
