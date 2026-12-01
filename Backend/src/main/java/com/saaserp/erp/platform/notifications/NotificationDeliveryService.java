package com.saaserp.erp.platform.notifications;

import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationDeliveryService {
    private final JdbcTemplate jdbc;
    private final UnavailableNotificationDeliveryPort provider;

    public NotificationDeliveryService(JdbcTemplate jdbc) {
        this.jdbc=jdbc;this.provider=new UnavailableNotificationDeliveryPort();
    }

    @Transactional
    public UUID enqueue(UUID eventId, String kind, UUID accountId, UUID companyId,
            String templateKey, String templateParametersJson) {
        if(eventId==null||kind==null||templateKey==null||templateParametersJson==null
                ||kind.length()>64||templateKey.length()>96) throw new IllegalArgumentException("Invalid notification");
        return jdbc.queryForObject("""
            SELECT platform.enqueue_stage06_notification(?::uuid,?::text,?::uuid,?::uuid,?::text,CAST(? AS jsonb))
            """,UUID.class,eventId,kind,accountId,companyId,templateKey,templateParametersJson);
    }

    @Transactional
    public boolean processNext() {
        // No external provider is configured; preserve queued/unavailable state.
        return false;
    }

    public java.util.Map<String,Long> status() {
        Long queued=jdbc.queryForObject("SELECT count(*) FROM platform.notification_deliveries WHERE status IN ('QUEUED','IN_PROGRESS','UNAVAILABLE')",Long.class);
        Long failed=jdbc.queryForObject("SELECT count(*) FROM platform.notification_deliveries WHERE status='PERMANENT_FAILURE'",Long.class);
        return java.util.Map.of("queued",queued,"failed",failed);
    }
}
