package com.saaserp.erp.shared.tenant.infrastructure.credential;

import java.sql.*;
import java.util.Objects;
import javax.crypto.SecretKey;
import javax.sql.DataSource;
import com.saaserp.erp.shared.tenant.application.credential.*;

/** Key material stays in the operator's purpose-scoped provider; only the nonce counter is in PostgreSQL. */
public final class JdbcCredentialKeys implements CredentialKeys {
    public interface Material {
        String activeVersion();
        SecretKey resolve(String version);
    }
    private final String database;
    private final CredentialBinding.Purpose purpose;
    private final Material material;
    private final DataSource control;
    public JdbcCredentialKeys(String database,CredentialBinding.Purpose purpose,Material material,DataSource control){
        if(!"hich_erp".equals(database)&&!"hich_erp_test".equals(database))throw new IllegalArgumentException("Invalid key database");
        this.database=database;this.purpose=Objects.requireNonNull(purpose);this.material=Objects.requireNonNull(material);this.control=Objects.requireNonNull(control);
    }
    @Override public String database(){return database;}
    @Override public CredentialBinding.Purpose purpose(){return purpose;}
    @Override public String activeVersion(){return material.activeVersion();}
    @Override public SecretKey resolve(String version){return material.resolve(version);}
    @Override public byte[] reserveNonce(String version){
        try(var c=control.getConnection()){
            if(!database.equals(c.getCatalog())||!c.getAutoCommit())throw new SQLException();
            var physical=c.unwrap(org.postgresql.core.BaseConnection.class);
            if(physical.getTransactionState()!=org.postgresql.core.TransactionState.IDLE)throw new SQLException();
            try(var durable=c.createStatement();var settings=durable.executeQuery("SELECT current_setting('fsync')='on' AND current_setting('synchronous_commit') IN ('on','remote_apply','remote_write')")){
                if(!settings.next()||!settings.getBoolean(1))throw new SQLException();
            }
            try(var q=c.prepareStatement("SELECT platform.reserve_credential_nonce(?,?)")){
                q.setQueryTimeout(2);q.setString(1,purpose.name());q.setString(2,version);
                try(var rows=q.executeQuery()){if(!rows.next())throw new SQLException();byte[] nonce=rows.getBytes(1);if(nonce==null||nonce.length!=12||physical.getTransactionState()!=org.postgresql.core.TransactionState.IDLE)throw new SQLException();return nonce;}
            }
        }catch(SQLException failure){throw new IllegalStateException("Credential nonce unavailable");}
    }
    @Override public String toString(){return "JdbcCredentialKeys[REDACTED]";}
}
