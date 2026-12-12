package com.saaserp.erp.security;

import java.sql.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

/** Rehearses the owner SQL on the accepted isolated database, always rolling back every fixture/global change. */
class SessionCutoverDatabaseIntegrationTest {
    Connection connection()throws Exception {
        String url="jdbc:postgresql://"+System.getenv("TEST_DB_HOST")+":"+System.getenv("TEST_DB_PORT")+"/"+System.getenv("TEST_DB_NAME");
        var c=DriverManager.getConnection(url,System.getenv("TEST_DB_MIGRATION_USER"),System.getenv("TEST_DB_MIGRATION_PASSWORD"));
        assertThat(query(c,"SELECT current_database()" )).isEqualTo("hich_erp_test");
        assertThat(query(c,"SELECT current_user")).isEqualTo("hich_migrator_test");c.setAutoCommit(false);return c;
    }
    String query(Connection c,String sql)throws Exception {try(var s=c.createStatement();var r=s.executeQuery(sql)){r.next();return r.getString(1);}}
    void execute(Connection c,String sql)throws Exception {try(var s=c.createStatement()){s.execute(sql);}}
    UUID seed(Connection c)throws Exception {
        UUID account=UUID.randomUUID(), company=UUID.randomUUID();
        var encoder=new org.springframework.security.crypto.argon2.Argon2PasswordEncoder(16,32,1,65536,3);
        try(var insert=c.prepareStatement("INSERT INTO platform.accounts(id,normalized_email,password_hash) VALUES (?,?,?)")) {
            insert.setObject(1,account);insert.setString(2,account+"@example.test");
            insert.setString(3,encoder.encode(UUID.randomUUID().toString()));insert.executeUpdate();
        }
        execute(c,"INSERT INTO platform.auth_companies(id,hostname) VALUES ('"+company+"','"+company+".test')");
        execute(c,"INSERT INTO platform.company_memberships(account_id,company_id,membership_status) VALUES ('"+account+"','"+company+"','ACTIVE')");
        execute(c,"INSERT INTO platform.authentication_sessions(id,account_id,company_id,hostname,account_version,membership_version,company_version) VALUES ('"+UUID.randomUUID()+"','"+account+"','"+company+"','"+company+".test',1,1,1)");
        execute(c,"WITH instant AS (SELECT clock_timestamp() AS t) INSERT INTO platform.platform_administrator_sessions(id,account_id,session_binding_digest,hostname,account_version,hardware_assurance,credential_id_digest,attestation_evidence_digest,attestation_verified_at,created_at,last_access_at,expires_at) SELECT '"+UUID.randomUUID()+"','"+account+"','"+"a".repeat(64)+"','admin.hich.com',1,'HARDWARE_ATTESTED','"+"b".repeat(64)+"','"+"c".repeat(64)+"',t,t,t,t+interval '1 hour' FROM instant");
        execute(c,"INSERT INTO platform.account_totp(account_id,company_id,secret_ciphertext,last_step) VALUES ('"+account+"','"+company+"','opaque-isolated-factor-fixture',55)");
        execute(c,"INSERT INTO platform.recovery_codes(account_id,company_id,digest) VALUES ('"+account+"','"+company+"','"+"d".repeat(64)+"')");
        return account;
    }
    String sql(UUID actor,UUID correlation)throws Exception {
        String text=Files.readString(Path.of("../infrastructure/redis/session-security-cutover.sql"));
        // The production BEGIN/COMMIT are replaced by this test's outer transaction, never executed.
        return text.lines().filter(line->!line.startsWith("\\")&&!line.startsWith("--")&&!line.equals("BEGIN;")&&!line.equals("COMMIT;"))
            .collect(java.util.stream.Collectors.joining("\n"))
            .replace(":'actor_id'","'"+actor+"'").replace(":'correlation_id'","'"+correlation+"'")
            .replace(":'next_epoch'","'isolated_cutover_00001'");
    }
    String factors(Connection c,UUID account)throws Exception {
        return query(c,"SELECT encode(sha256(convert_to((SELECT row_to_json(t)::text FROM platform.account_totp t WHERE account_id='"+account+"') || (SELECT row_to_json(r)::text FROM platform.recovery_codes r WHERE account_id='"+account+"'),'UTF8')),'hex')");
    }
    @Test void approvedSqlRevokesCompanyAndAdministratorGrantsAuditsAndPreservesFactors()throws Exception {
        try(var c=connection()) {try {
            UUID account=seed(c),correlation=UUID.randomUUID();String before=factors(c,account);
            execute(c,sql(account,correlation));
            for(String table:List.of("authentication_sessions","platform_administrator_sessions"))
                assertThat(query(c,"SELECT count(*) FROM platform."+table+" WHERE revoked_at IS NULL")).isEqualTo("0");
            assertThat(query(c,"SELECT count(*) FROM platform.security_audit_events WHERE correlation_id='"+correlation+"' AND actor_id='"+account+"' AND action='SESSIONS_REVOKED' AND outcome='SUCCEEDED'")).isEqualTo("1");
            assertThat(factors(c,account)).isEqualTo(before);
        } finally {c.rollback();}}
    }
    @Test void failedCutoverAuditRollsBackAllRevocations()throws Exception {
        try(var c=connection()) {try {
            UUID account=seed(c);String before=factors(c,account);var point=c.setSavepoint();
            assertThatThrownBy(()->execute(c,sql(UUID.randomUUID(),UUID.randomUUID()))).isInstanceOf(SQLException.class);
            c.rollback(point);
            for(String table:List.of("authentication_sessions","platform_administrator_sessions"))
                assertThat(query(c,"SELECT count(*) FROM platform."+table+" WHERE account_id='"+account+"' AND revoked_at IS NULL")).isEqualTo("1");
            assertThat(factors(c,account)).isEqualTo(before);
        } finally {c.rollback();}}
    }
}
