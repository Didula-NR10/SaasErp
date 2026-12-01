package com.saaserp.erp.platform.administration;

import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import com.saaserp.erp.platform.identity.application.FactorCryptography;
import com.saaserp.erp.platform.identity.application.PasswordVerification;
import com.saaserp.erp.platform.audit.application.CorrelationIdContext;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlatformAdminService {
    private final JdbcTemplate jdbc;
    private final PasswordVerification passwords;
    private final FactorCryptography crypto;
    private final PlatformAdminCeremonies ceremonies;

    public PlatformAdminService(JdbcTemplate jdbc, PasswordVerification passwords, FactorCryptography crypto,PlatformAdminCeremonies ceremonies) {
        this.jdbc=jdbc;
        this.passwords=passwords;
        this.crypto=crypto;
        this.ceremonies=ceremonies;
    }

    @Transactional
    public boolean initiateBootstrap(String rawToken,Instant expiresAt) {
        if(rawToken==null||rawToken.length()<43||rawToken.length()>128) throw new IllegalArgumentException("Invalid bootstrap token");
        UUID id=UUID.randomUUID();
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.initiate_first_administrator_bootstrap(?,?,?,?)
            """,Boolean.class,id,crypto.digest(rawToken),java.sql.Timestamp.from(expiresAt),CorrelationIdContext.current()));
    }

    @Transactional
    public PlatformAdminCeremonies.Challenge beginStepUp(PlatformSessionContext session,String permission,String targetType,
            String targetId,Map<String,String> parameters) {
        if(!java.util.Set.of("ACCOUNT","PERMISSION","RESOURCE","ANNOUNCEMENT","SUPPORT_TICKET").contains(targetType))
            throw new IllegalArgumentException("Invalid target type");
        if(parameters.size()>32||parameters.entrySet().stream().anyMatch(e->e.getKey()==null||e.getValue()==null
            ||!e.getKey().matches("[A-Za-z][A-Za-z0-9]{0,63}")||!e.getValue().matches("[A-Za-z0-9._:-]{1,128}")))
            throw new IllegalArgumentException("Invalid operation parameters");
        String canonical=parameters.entrySet().stream().sorted(Map.Entry.comparingByKey())
            .map(entry->entry.getKey()+"="+entry.getValue()).reduce("",(left,right)->left.isBlank()?right:left+"&"+right);
        String digest=crypto.digest(canonical);
        UUID id=UUID.randomUUID();
        String options=ceremonies.assertionOptions(session);
        boolean created=Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.begin_platform_step_up(?,?,?,?,?,?,?,?,?,?,?)
            """,Boolean.class,id,session.sessionId(),session.accountId(),session.sessionBindingDigest(),
            session.hostname(),permission,targetType,targetId,digest,options,CorrelationIdContext.current()));
        if(!created) throw new IllegalStateException("Platform step-up unavailable");
        return ceremonies.stepUpOptions(session,id,options);
    }

    public boolean verifyStepUp(PlatformSessionContext session,UUID stepUpId,String assertion) {
        return ceremonies.verifyStepUp(session,stepUpId,assertion);
    }

    public UUID requestPolicyChange(PlatformSessionContext session,long expectedVersion,boolean requested,
            UUID stepUpId,String idempotencyDigest) {
        UUID id=UUID.randomUUID();
        boolean created=Boolean.TRUE.equals(jdbc.queryForObject("SELECT platform.request_registration_policy_change(?,?,?,?,?,?,?,?,?,?)",Boolean.class,
            id,session.sessionId(),session.accountId(),session.sessionBindingDigest(),session.hostname(),expectedVersion,
            requested,stepUpId,idempotencyDigest,CorrelationIdContext.current()));
        return created?id:null;
    }
    public boolean approvePolicyChange(PlatformSessionContext session,UUID approval,UUID stepUpId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT platform.approve_registration_policy_change(?,?,?,?,?,?,?)",Boolean.class,
            approval,session.sessionId(),session.accountId(),session.sessionBindingDigest(),session.hostname(),stepUpId,CorrelationIdContext.current()));
    }

    @Transactional
    public boolean changeRegistrationPolicy(PlatformSessionContext session,boolean enabled,
            long expectedVersion,UUID stepUpId,UUID approvalId,String idempotencyKey) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.change_registration_policy(?,?,?,?,?,?,?,?,?,?)
            """,Boolean.class,session.sessionId(),session.accountId(),session.sessionBindingDigest(),
            session.hostname(),expectedVersion,enabled,stepUpId,approvalId,CorrelationIdContext.current(),
            crypto.digest(idempotencyKey)));
    }

    public Map<String,Object> registrationPolicy(PlatformSessionContext session) {
        var rows=jdbc.queryForList("""
            SELECT manual_approval_required,version,updated_at,updated_by
            FROM platform.customer_registration_policy(?,?,?,?)
            """,session.sessionId(),session.accountId(),session.sessionBindingDigest(),session.hostname());
        if(rows.isEmpty()) throw new IllegalStateException("Registration policy unavailable");
        return rows.getFirst();
    }

    public UUID invite(PlatformSessionContext session,String email,String role,String rawToken,
            String idempotencyKey,Instant expiresAt) {
        return jdbc.queryForObject("""
            SELECT platform.create_administrator_invitation(?,?,?,?,?,?,?,?,?,?)
            """,UUID.class,session.sessionId(),session.accountId(),session.sessionBindingDigest(),
            session.hostname(),email.strip().toLowerCase(java.util.Locale.ROOT),role,crypto.digest(rawToken),
            crypto.digest(idempotencyKey),java.sql.Timestamp.from(expiresAt),CorrelationIdContext.current());
    }

}
