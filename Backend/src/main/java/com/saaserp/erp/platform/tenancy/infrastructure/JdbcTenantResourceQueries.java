package com.saaserp.erp.platform.tenancy.infrastructure;

import java.sql.*;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.tenancy.application.TenantResourceQueries;
import com.saaserp.erp.shared.tenant.application.*;
import com.saaserp.erp.shared.tenant.domain.*;
import com.saaserp.erp.shared.tenant.infrastructure.pool.BoundedTenantConnectionProvider;
import org.springframework.security.access.AccessDeniedException;

/** Every tenant operation binds and commits current server authority on the actual restricted connection. */
public final class JdbcTenantResourceQueries implements TenantResourceQueries,AutoCloseable {
    private static final int MAX_IN_FLIGHT_PER_COMPANY=12;
    private final BoundedTenantConnectionProvider provider;
    private final JdbcTenantOperationFence fence;
    private final AutoCloseable ownedControl;
    private final java.util.concurrent.Semaphore outstanding=new java.util.concurrent.Semaphore(BoundedTenantConnectionProvider.MAX_QUEUED,true);
    private final java.util.concurrent.ConcurrentHashMap<java.util.UUID,Integer> perCompany=new java.util.concurrent.ConcurrentHashMap<>();
    public JdbcTenantResourceQueries(BoundedTenantConnectionProvider provider,JdbcTenantOperationFence fence){this(provider,fence,null);}
    public JdbcTenantResourceQueries(BoundedTenantConnectionProvider provider,JdbcTenantOperationFence fence,AutoCloseable ownedControl){this.ownedControl=ownedControl;this.provider=java.util.Objects.requireNonNull(provider);this.fence=java.util.Objects.requireNonNull(fence);}
    @FunctionalInterface public interface SqlWork<T>{T execute(Connection connection,String validatedSchema)throws Exception;}
    /** Internal server repository callback only. No HTTP endpoint accepts SQL, permissions, tenant IDs or callbacks. */
    public <T>T execute(SessionGrant principal,String product,String permission,SqlWork<T> work) {
        try(var operation=fence.begin(principal,product,permission);var admitted=admit(principal.companyId())) {
            var tenant=new TenantId(principal.companyId());String identifier=tenant.toString();Connection c=null;
            try(var context=TenantContextHolder.bind(new TenantContext(tenant))) {
                c=provider.getConnection(identifier);
                boolean transactionEnded=false;
                try {
                    c.setAutoCommit(false);
                    try(var q=c.prepareStatement("SELECT tenant_admission.authorize_tenant_operation(?)")) {
                        q.setQueryTimeout(2);q.setObject(1,operation.token());try(var r=q.executeQuery()){if(!r.next()||!r.getBoolean(1))throw denied();}
                    }
                    T result=work.execute(c,TenantSchemaIdentifier.from(tenant).value());
                    c.commit(); // The deferred authority trigger and server deadline participate in this commit.
                    transactionEnded=true;
                    return result;
                }catch(Exception|Error failure){
                    if(failure instanceof InterruptedException)Thread.currentThread().interrupt();
                    try{if(!c.isClosed())c.rollback();transactionEnded=true;}catch(SQLException uncertain){try{c.abort(Runnable::run);}catch(SQLException ignored){/* Provider will discard uncertain state. */}}
                    if(failure instanceof Error error)throw error;
                    throw denied();
                }
                finally{try{if(!c.isClosed()){if(transactionEnded)c.setAutoCommit(true);else c.abort(Runnable::run);}}finally{provider.releaseConnection(identifier,c);}}
            }
        }catch(Exception unavailable){throw denied();}
    }
    @Override public Status readiness(SessionGrant principal,String product) {
        return execute(principal,product,"erp.inventory.read",(c,schema) -> {
            try(var q=c.prepareStatement("SELECT manifest_version=2 AND resource_digest=? FROM "+schema+".tenant_resource_manifest WHERE product_code=?")) {
                q.setQueryTimeout(2);q.setString(1,TenantProvisioningManifest.DIGEST);q.setString(2,product);
                try(var r=q.executeQuery()){if(!r.next()||!r.getBoolean(1))throw denied();return new Status(principal.companyId(),product,true);}
            }
        });
    }
    private AutoCloseable admit(java.util.UUID company) {
        if(!outstanding.tryAcquire())throw denied();
        var accepted=new java.util.concurrent.atomic.AtomicBoolean();
        perCompany.compute(company,(id,count)->{
            int used=count==null?0:count;
            if(used>=MAX_IN_FLIGHT_PER_COMPANY)return count;
            accepted.set(true);return used+1;
        });
        if(!accepted.get()){outstanding.release();throw denied();}
        var closed=new java.util.concurrent.atomic.AtomicBoolean();
        return ()->{if(closed.compareAndSet(false,true)){perCompany.computeIfPresent(company,(id,count)->count==1?null:count-1);outstanding.release();}};
    }
    @Override public void close(){provider.close();if(ownedControl!=null)try{ownedControl.close();}catch(Exception unavailable){throw denied();}}
    private static AccessDeniedException denied(){return new AccessDeniedException("Tenant operation rejected");}
}
