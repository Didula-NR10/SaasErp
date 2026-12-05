package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.sql.*;
import java.util.*;
import javax.sql.DataSource;
import com.saaserp.erp.shared.tenant.application.credential.*;
import com.saaserp.erp.shared.tenant.domain.TenantId;

/** Existing central API identity gets only the reviewed runtime envelope read capability. */
public final class JdbcRuntimeCredentialRepository implements RuntimeCredentialRepository {
    private final DataSource central;
    private final String database;
    public JdbcRuntimeCredentialRepository(DataSource central,String database){
        if(!Set.of("hich_erp","hich_erp_test").contains(database))throw new IllegalArgumentException("Invalid credential database");
        if(!(central instanceof com.zaxxer.hikari.HikariDataSource bounded)||bounded.getMaximumPoolSize()<1||bounded.getMaximumPoolSize()>2
                ||bounded.getMinimumIdle()!=0||bounded.getConnectionTimeout()<250||bounded.getConnectionTimeout()>2000)throw new IllegalArgumentException("Bounded credential control datasource required");
        this.central=Objects.requireNonNull(central);this.database=database;
    }
    @Override public Optional<EncryptedCredential> active(TenantId tenant){return load(tenant,null).map(Row::envelope);}
    @Override public boolean usable(EncryptedCredential expected,boolean requireActive){
        CredentialBinding binding=expected.binding();
        return binding.purpose()==CredentialBinding.Purpose.RUNTIME && binding.database().equals(database)
            && load(binding.tenant(),binding.generation()).filter(r->r.envelope.binding().equals(binding)
                &&r.envelope.keyVersion().equals(expected.keyVersion())
                &&Arrays.equals(r.envelope.nonce(),expected.nonce())&&Arrays.equals(r.envelope.ciphertext(),expected.ciphertext())
                &&(!requireActive||r.active)).isPresent();
    }
    private record Row(EncryptedCredential envelope,boolean active){}
    private Optional<Row> load(TenantId tenant,Long generation){
        try(var c=central.getConnection()){
            if(!database.equals(c.getCatalog()))throw new SQLException();
            try(var q=c.prepareStatement("SELECT * FROM platform.load_tenant_runtime_credential(?,?)")){
                q.setQueryTimeout(2);q.setObject(1,tenant.value());if(generation==null)q.setNull(2,Types.BIGINT);else q.setLong(2,generation);
                try(var r=q.executeQuery()){
                    if(!r.next())return Optional.empty();
                    var binding=new CredentialBinding(tenant,database,CredentialBinding.Purpose.RUNTIME,r.getLong("generation"),r.getTimestamp("expires_at").toInstant());
                    var envelope=new EncryptedCredential(binding,r.getString("key_version"),r.getBytes("nonce"),r.getBytes("ciphertext"));
                    Row row=new Row(envelope,"ACTIVE".equals(r.getString("state")));if(r.next())throw new SQLException();return Optional.of(row);
                }
            }
        }catch(Exception failure){throw new IllegalStateException("Runtime credential authority unavailable");}
    }
}
