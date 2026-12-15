package com.saaserp.erp.shared.tenant.infrastructure.pool;

import java.sql.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.locks.LockSupport;
import com.zaxxer.hikari.HikariDataSource;
import com.saaserp.erp.shared.tenant.application.credential.*;

/** Durable PostgreSQL coordinator shared by all processes of one deployment database. */
public final class JdbcTenantConnectionAdmission implements TenantConnectionAdmission {
    private final HikariDataSource control;
    private final UUID instance;
    private final boolean reclamation;
    private final Map<UUID,CredentialBinding> bindings=new java.util.concurrent.ConcurrentHashMap<>();
    public JdbcTenantConnectionAdmission(HikariDataSource control,UUID instance,int central,int workers,int controls)throws SQLException{
        this.control=Objects.requireNonNull(control);this.instance=Objects.requireNonNull(instance);
        if(control.getMaximumPoolSize()>controls||control.getMaximumPoolSize()>2||control.getMinimumIdle()!=0||control.getConnectionTimeout()>2000)throw rejected();
        call("SELECT platform.register_tenant_budget(?,?,?,?)",Duration.ofSeconds(2),instance,central,workers,controls);
        reclamation=Boolean.TRUE.equals(call("SELECT pg_catalog.to_regprocedure('platform.next_tenant_idle_reclaim(uuid)') IS NOT NULL",Duration.ofSeconds(2)));
    }
    @Override public boolean supportsIdleReclamation(){return reclamation;}
    @Override public Optional<Reclaim> nextIdleReclaim()throws SQLException{
        if(!reclamation)return Optional.empty();
        Object token=call("SELECT platform.next_tenant_idle_reclaim(?)",Duration.ofMillis(500),instance);
        CredentialBinding binding=bindings.get(token==null?new UUID(0,0):token);
        return binding==null?Optional.empty():Optional.of(new Reclaim(binding,1));
    }
    @Override public Queue enterQueue(Duration remaining)throws SQLException{
        UUID token=(UUID)call("SELECT platform.enter_tenant_pool_queue(?)",remaining,instance);
        return ()->call("SELECT platform.leave_tenant_pool_queue(?,?)",Duration.ofSeconds(2),token,instance);
    }
    @Override public Generation reserveGeneration(CredentialBinding binding,Duration remaining)throws SQLException{
        if(binding.purpose()!=CredentialBinding.Purpose.RUNTIME)throw rejected();
        UUID token=(UUID)call("SELECT platform.reserve_tenant_pool(?,?,?)",remaining,binding.tenant().value(),binding.generation(),instance);
        bindings.put(token,binding);
        return new Generation(){
            @Override public Physical reservePhysical(Duration remaining)throws SQLException{
                long deadline=System.nanoTime()+Math.min(remaining.toNanos(),Duration.ofSeconds(2).toNanos());
                UUID reserved;
                do{
                    reserved=(UUID)call(reclamation?"SELECT platform.try_reserve_tenant_physical(?,?)":"SELECT platform.reserve_tenant_physical(?,?)",left(deadline),token,instance);
                    if(reserved!=null)break;
                    LockSupport.parkNanos(Duration.ofMillis(10).toNanos());
                    if(Thread.currentThread().isInterrupted())throw rejected();
                }while(System.nanoTime()<deadline);
                if(reserved==null)throw rejected();
                UUID physical=reserved;
                return new Physical(){
                    @Override public boolean claimIdle()throws SQLException{
                        return reclamation&&Boolean.TRUE.equals(call("SELECT platform.claim_tenant_idle_physical(?,?)",Duration.ofMillis(500),physical,instance));
                    }
                    @Override public void bind(Connection connection)throws SQLException{
                        try(var q=connection.prepareStatement("SELECT tenant_admission.bind_runtime_connection(?)")){q.setQueryTimeout(1);q.setObject(1,physical);q.execute();}
                        catch(SQLException failure){throw rejected();}
                    }
                    @Override public void releaseAfterClose()throws SQLException{
                        long deadline=System.nanoTime()+Duration.ofSeconds(2).toNanos();
                        do{
                            if(Boolean.TRUE.equals(call("SELECT platform.release_tenant_physical(?,?)",left(deadline),physical,instance)))return;
                            LockSupport.parkNanos(Duration.ofMillis(10).toNanos());
                        }while(System.nanoTime()<deadline);
                        throw rejected(); // Capacity stays reserved; never assume network close means backend quiescence.
                    }
                    @Override public String toString(){return "TenantPhysicalAdmission[REDACTED]";}
                };
            }
            @Override public boolean releaseIfQuiescent()throws SQLException{boolean released=Boolean.TRUE.equals(call("SELECT platform.release_tenant_pool(?,?)",Duration.ofSeconds(2),token,instance));if(released)bindings.remove(token);return released;}
            @Override public String toString(){return "TenantGenerationAdmission[REDACTED]";}
        };
    }
    private Object call(String sql,Duration remaining,Object...parameters)throws SQLException{
        long deadline=System.nanoTime()+Math.min(remaining.toNanos(),Duration.ofSeconds(2).toNanos());
        while(true){
            try(var c=control.getConnection()){
                Duration left=left(deadline);
                c.setNetworkTimeout(Runnable::run,(int)Math.max(1,left.toMillis()));
                try(var q=c.prepareStatement(sql)){
                    q.setQueryTimeout((int)Math.max(1,(left.toMillis()+999)/1000));
                    for(int i=0;i<parameters.length;i++)q.setObject(i+1,parameters[i]);
                    try(var rows=q.executeQuery()){if(!rows.next())throw rejected();return rows.getObject(1);}
                }
            }catch(SQLException failure){
                if(!("55P03".equals(failure.getSQLState())||"53300".equals(failure.getSQLState()))||System.nanoTime()>=deadline)throw rejected();
                LockSupport.parkNanos(Duration.ofMillis(10).toNanos());
                if(Thread.currentThread().isInterrupted())throw rejected();
            }
        }
    }
    private static Duration left(long deadline)throws SQLException{long nanos=deadline-System.nanoTime();if(nanos<=0)throw rejected();return Duration.ofNanos(nanos);}
    private static SQLException rejected(){return new SQLException("Deployment tenant admission unavailable");}
    @Override public String toString(){return "JdbcTenantConnectionAdmission[REDACTED]";}
}
