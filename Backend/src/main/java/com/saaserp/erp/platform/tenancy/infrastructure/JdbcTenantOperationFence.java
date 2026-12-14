package com.saaserp.erp.platform.tenancy.infrastructure;

import java.sql.*;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.*;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.security.access.AccessDeniedException;
import com.saaserp.erp.platform.identity.application.IdentityRepository;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.shared.tenant.application.TenantContext;
import com.saaserp.erp.shared.tenant.application.credential.TenantOperationFence;

/** Captures server principal before asynchronous admission; database time/current authority remains decisive. */
public final class JdbcTenantOperationFence implements TenantOperationFence {
    private final HikariDataSource control;
    private final IdentityRepository identities;
    private final ThreadLocal<Scope> current=new ThreadLocal<>();
    public JdbcTenantOperationFence(HikariDataSource control,IdentityRepository identities) {
        if(control==null||control.getMaximumPoolSize()<1||control.getMaximumPoolSize()>2||control.getMinimumIdle()!=0||control.getConnectionTimeout()>2000)throw new IllegalArgumentException("Bounded runtime control required");
        this.control=control;this.identities=java.util.Objects.requireNonNull(identities);
    }
    public final class Scope implements AutoCloseable {
        final SessionGrant grant;final String product,permission;
        final AtomicReference<UUID> token=new AtomicReference<>();final AtomicBoolean closed=new AtomicBoolean();
        Scope(SessionGrant grant,String product,String permission){this.grant=grant;this.product=product;this.permission=permission;}
        public UUID token(){UUID value=token.get();if(value==null||closed.get())throw denied();return value;}
        @Override public void close(){
            boolean first=closed.compareAndSet(false,true);if(current.get()==this)current.remove();
            if(first&&token.get()!=null)try{call("SELECT platform.release_tenant_operation_context(?)",Duration.ofSeconds(2),r -> null,token.get());}catch(RuntimeException unavailable){/* Expiry retains the hard cap until writer cleanup succeeds. */}
        }
        @Override public String toString(){return "TenantOperationScope[REDACTED]";}
    }
    public Scope begin(SessionGrant principal,String product,String permission) {
        if(current.get()!=null||principal==null||principal.companyId()==null||product==null||!java.util.Set.of("mobile_shop","salon").contains(product)
                ||permission==null||!permission.matches("erp\\.[a-z]+\\.[a-z]+"))throw denied();
        var scope=new Scope(principal,product,permission);current.set(scope);return scope;
    }
    @Override public Preparation prepare(TenantContext context) {
        Scope scope=current.get();if(scope==null||scope.closed.get()||!scope.grant.companyId().equals(context.tenantId().value()))throw denied();
        return remaining -> {
            if(scope.closed.get()||!identities.isCurrent(scope.grant))throw denied();
            UUID token=call("SELECT platform.issue_tenant_operation_context(?,?,?,?,?,?)",remaining,r -> r.getObject(1,UUID.class),
                    scope.grant.id(),scope.grant.accountId(),scope.grant.companyId(),scope.grant.hostname(),scope.product,scope.permission);
            if(token==null||!scope.token.compareAndSet(null,token)||scope.closed.get())throw denied();
            var closed=new AtomicBoolean();
            return new Lease(){
                @Override public boolean current(){return !closed.get()&&!scope.closed.get()&&Boolean.TRUE.equals(call("SELECT platform.tenant_operation_context_current(?)",Duration.ofSeconds(2),r -> r.getBoolean(1),token));}
                @Override public void close(){closed.set(true);}
            };
        };
    }
    @FunctionalInterface private interface Row<T>{T read(ResultSet row)throws SQLException;}
    private <T>T call(String sql,Duration remaining,Row<T> read,Object...args) {
        long deadline=System.nanoTime()+Math.min(remaining.toNanos(),Duration.ofSeconds(2).toNanos());
        try(var c=control.getConnection()) {
            long left=deadline-System.nanoTime();if(left<=0||!c.getAutoCommit())throw denied();
            c.setNetworkTimeout(Runnable::run,(int)Math.max(1,left/1_000_000));
            try(var q=c.prepareStatement(sql)){q.setQueryTimeout(1);for(int i=0;i<args.length;i++)q.setObject(i+1,args[i]);try(var r=q.executeQuery()){if(!r.next())throw denied();return read.read(r);}}
        }catch(Exception failure){throw denied();}
    }
    private static AccessDeniedException denied(){return new AccessDeniedException("Current tenant authority unavailable");}
}
