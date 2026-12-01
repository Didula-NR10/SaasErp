package com.saaserp.erp.platform.operations;

import com.saaserp.erp.platform.authorization.application.PlatformAuthorizationService;
import com.saaserp.erp.platform.authorization.domain.Permission;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class OperationalManagementService {
    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;
    private final PlatformAuthorizationService platformAuthorization;
    private final ObjectMapper json;

    public OperationalManagementService(JdbcTemplate jdbc,StringRedisTemplate redis,
            PlatformAuthorizationService platformAuthorization,ObjectMapper json) {
        this.jdbc=jdbc;this.redis=redis;this.platformAuthorization=platformAuthorization;this.json=json;
    }

    public JsonNode dashboard(PlatformSessionContext session) {
        platformAuthorization.require(session,new Permission("platform.dashboard.read"));
        String value=jdbc.queryForObject("SELECT platform.dashboard_summary(?,?,?,?::text)::text",
            String.class,session.sessionId(),session.accountId(),session.sessionBindingDigest(),session.hostname());
        try{return json.readTree(value);}catch(JacksonException invalid){throw new IllegalStateException("Invalid dashboard read model",invalid);}
    }

    public AuditPage audit(PlatformSessionContext session,String actor,String action,String outcome,
            String correlationId,UUID companyId,Instant from,Instant to,int page,int size) {
        platformAuthorization.require(session,new Permission("platform.audit.read"));
        if(page<0||size<1||size>100||(from!=null&&to!=null&&from.isAfter(to))) throw new IllegalArgumentException("Invalid audit query");
        if(from==null) from=Instant.now().minus(java.time.Duration.ofDays(30));
        if(to==null) to=Instant.now();
        if(java.time.Duration.between(from,to).toDays()>366) throw new IllegalArgumentException("Audit range exceeds 366 days");
        UUID correlation=correlationId==null?null:UUID.fromString(correlationId);
        UUID actorId=actor==null?null:UUID.fromString(actor);
        long total=jdbc.queryForObject("""
            SELECT count(*) FROM platform.security_audit_events
            WHERE occurred_at>=? AND occurred_at<=?
              AND (? IS NULL OR actor_id=?)
              AND (? IS NULL OR action=?)
              AND (? IS NULL OR outcome=?)
              AND (? IS NULL OR correlation_id=?)
              AND (? IS NULL OR company_id=?)
            """,Long.class,from,to,actorId,actorId,action,action,outcome,outcome,
            correlation,correlation,companyId,companyId);
        List<AuditRecord> items=jdbc.query("""
            SELECT id,actor_id,company_id,action,target_type,target_id,outcome,occurred_at,correlation_id
            FROM platform.security_audit_events
            WHERE occurred_at>=? AND occurred_at<=?
              AND (? IS NULL OR actor_id=?)
              AND (? IS NULL OR action=?)
              AND (? IS NULL OR outcome=?)
              AND (? IS NULL OR correlation_id=?)
              AND (? IS NULL OR company_id=?)
            ORDER BY occurred_at DESC,id DESC LIMIT ? OFFSET ?
            """,(rs,n)->new AuditRecord(rs.getObject("id",UUID.class),rs.getObject("actor_id",UUID.class),
                rs.getObject("company_id",UUID.class),rs.getString("action"),rs.getString("target_type"),
                rs.getString("target_id"),rs.getString("outcome"),rs.getTimestamp("occurred_at").toInstant(),
                rs.getObject("correlation_id",UUID.class)),from,to,actorId,actorId,action,action,
            outcome,outcome,correlation,correlation,companyId,companyId,size,(long)page*size);
        return new AuditPage(items,page,size,total);
    }

    public HealthSummary health(PlatformSessionContext session) {
        platformAuthorization.require(session,new Permission("platform.operations.health.read"));
        String database="UNKNOWN";
        try { jdbc.queryForObject("SELECT 1",Integer.class);database="UP"; }
        catch(RuntimeException ignored){database="DOWN";}
        String redisStatus="UNKNOWN";
        try{redis.getConnectionFactory().getConnection().ping();redisStatus="UP";}
        catch(RuntimeException ignored){redisStatus="DOWN";}
        long queued=jdbc.queryForObject("""
            SELECT count(*) FROM platform.notification_deliveries
            WHERE status IN ('QUEUED','IN_PROGRESS','UNAVAILABLE')
            """,Long.class);
        long failed=jdbc.queryForObject("""
            SELECT count(*) FROM platform.notification_deliveries
            WHERE status='PERMANENT_FAILURE'
            """,Long.class);
        return new HealthSummary(database,redisStatus,queued,failed,
            java.util.Map.of("billing","UNAVAILABLE_PHASE_06","provisioning","UNAVAILABLE_PHASE_07"));
    }

    @Transactional
    public UUID createAnnouncement(PlatformSessionContext session,String title,String message,String severity,
            String audienceType,String audienceKey) {
        platformAuthorization.require(session,new Permission("platform.announcements.manage"));
        validateAnnouncement(title,message,severity,audienceType,audienceKey);
        return jdbc.queryForObject("""
            SELECT platform.create_stage06_announcement(?,?,?,?,?,?,?,?,?)
            """,UUID.class,session.sessionId(),session.accountId(),session.sessionBindingDigest(),
            session.hostname(),title.strip(),message.strip(),severity,audienceType,audienceKey);
    }

    @Transactional
    public void publishAnnouncement(PlatformSessionContext session,UUID id,long expectedVersion,Instant expiresAt) {
        platformAuthorization.require(session,new Permission("platform.announcements.publish"));
        if(expiresAt!=null&&expiresAt.isBefore(Instant.now())) throw new IllegalArgumentException("Invalid expiration");
        boolean updated=Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.publish_stage06_announcement(?,?,?,?,?,?,?)
            """,Boolean.class,session.sessionId(),session.accountId(),session.sessionBindingDigest(),
            session.hostname(),id,expectedVersion,expiresAt));
        if(!updated) throw new IllegalStateException("Announcement changed concurrently");
    }

    @Transactional
    public void withdrawAnnouncement(PlatformSessionContext session,UUID id,long expectedVersion) {
        platformAuthorization.require(session,new Permission("platform.announcements.manage"));
        boolean updated=Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.withdraw_stage06_announcement(?,?,?,?,?,?)
            """,Boolean.class,session.sessionId(),session.accountId(),session.sessionBindingDigest(),
            session.hostname(),id,expectedVersion));
        if(!updated) throw new IllegalStateException("Announcement changed concurrently");
    }

    public List<PublicAnnouncement> publicAnnouncements() {
        return jdbc.query("""
            SELECT id,title,message,severity,published_at,expires_at
            FROM platform.announcements
            WHERE state='PUBLISHED' AND audience_type='ALL_CUSTOMERS'
              AND (expires_at IS NULL OR expires_at>clock_timestamp())
            ORDER BY published_at DESC,id DESC LIMIT 100
            """,(rs,n)->new PublicAnnouncement(rs.getObject("id",UUID.class),rs.getString("title"),
                rs.getString("message"),rs.getString("severity"),
                rs.getTimestamp("published_at").toInstant(),
                rs.getTimestamp("expires_at")==null?null:rs.getTimestamp("expires_at").toInstant()));
    }

    private static void validateAnnouncement(String title,String message,String severity,String audienceType,String audienceKey) {
        if(title==null||title.strip().length()<3||title.strip().length()>160) throw new IllegalArgumentException("Invalid title");
        if(message==null||message.strip().length()<1||message.strip().length()>5000) throw new IllegalArgumentException("Invalid message");
        if(!java.util.Set.of("INFO","WARNING","MAINTENANCE","CRITICAL").contains(severity)) throw new IllegalArgumentException("Invalid severity");
        if(!java.util.Set.of("ALL_CUSTOMERS","CUSTOMER_ACCOUNT","COMPANY","PRODUCT").contains(audienceType)) throw new IllegalArgumentException("Invalid audience");
        if(!"ALL_CUSTOMERS".equals(audienceType)&&(audienceKey==null||audienceKey.length()>128)) throw new IllegalArgumentException("Invalid audience key");
    }

    public record AuditRecord(UUID id,UUID actorId,UUID companyId,String action,String targetType,String targetId,
        String outcome,Instant occurredAt,UUID correlationId){}
    public record AuditPage(List<AuditRecord> items,int page,int size,long totalElements){}
    public record HealthSummary(String database,String redis,long notificationQueue,long failedNotifications,
        java.util.Map<String,String> unavailable){}
    public record PublicAnnouncement(UUID id,String title,String message,String severity,Instant publishedAt,Instant expiresAt){}
}
