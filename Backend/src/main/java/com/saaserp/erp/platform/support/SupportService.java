package com.saaserp.erp.platform.support;

import com.saaserp.erp.platform.authorization.application.PlatformAuthorizationService;
import com.saaserp.erp.platform.authorization.domain.Permission;
import com.saaserp.erp.platform.authorization.domain.PlatformSessionContext;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SupportService {
    private static final Set<String> CATEGORIES = Set.of("ACCOUNT","BILLING","CATALOGUE","MEMBERSHIP","SECURITY","TECHNICAL");
    private static final Set<String> PRIORITIES = Set.of("LOW","NORMAL","HIGH","URGENT");
    private final JdbcTemplate jdbc;
    private final PlatformAuthorizationService platformAuthorization;

    public SupportService(JdbcTemplate jdbc, PlatformAuthorizationService platformAuthorization) {
        this.jdbc = jdbc;
        this.platformAuthorization = platformAuthorization;
    }

    @Transactional
    public UUID create(SessionGrant actor, String subject, String category, String description, String priority) {
        validateText(subject,3,160,"subject");
        validateText(description,1,5000,"description");
        String normalizedCategory = allow(category,CATEGORIES,"category").toUpperCase(Locale.ROOT);
        String normalizedPriority = allow(priority == null ? "NORMAL" : priority,PRIORITIES,"priority").toUpperCase(Locale.ROOT);
        return jdbc.queryForObject("""
            SELECT platform.create_support_ticket(?,?,?,?,?,?,?,?)
            """, UUID.class, actor.id(), actor.accountId(), actor.hostname(), actor.companyId(), subject.strip(),
            normalizedCategory, description.strip(), normalizedPriority);
    }

    public TicketPage platformList(PlatformSessionContext session, String status, String priority,
            UUID assignedAdmin, int page, int size) {
        platformAuthorization.require(session,new Permission("platform.support.read"));
        validatePage(page,size);
        validateOptionalStatus(status);
        if(priority != null && !PRIORITIES.contains(priority.toUpperCase(Locale.ROOT))) throw new IllegalArgumentException("Invalid priority");
        Boolean supportOfficerOnly=jdbc.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM platform.platform_account_roles par
              WHERE par.account_id=? AND par.active AND par.role_code='PLATFORM_SUPPORT_OFFICER')
              AND NOT EXISTS(SELECT 1 FROM platform.platform_account_roles privileged
                WHERE privileged.account_id=? AND privileged.active
                  AND privileged.role_code IN ('PLATFORM_SUPER_ADMIN','PLATFORM_ADMIN'))
            """,Boolean.class,session.accountId(),session.accountId());
        if(Boolean.TRUE.equals(supportOfficerOnly)) assignedAdmin=session.accountId();
        long total=jdbc.queryForObject("""
            SELECT count(*) FROM platform.support_tickets
            WHERE (? IS NULL OR status=?) AND (? IS NULL OR priority=?)
              AND (? IS NULL OR assigned_admin_id=?)
            """,Long.class,status,status,priority,priority,assignedAdmin,assignedAdmin);
        List<Ticket> items=jdbc.query("""
            SELECT id,account_id,company_id,subject,category,description,priority,status,assigned_admin_id,version,created_at,updated_at
            FROM platform.support_tickets
            WHERE (? IS NULL OR status=?) AND (? IS NULL OR priority=?)
              AND (? IS NULL OR assigned_admin_id=?)
            ORDER BY updated_at DESC,id DESC LIMIT ? OFFSET ?
            """,(rs,n)->new Ticket(rs.getObject("id",UUID.class),rs.getObject("account_id",UUID.class),
                rs.getObject("company_id",UUID.class),rs.getString("subject"),rs.getString("category"),
                rs.getString("description"),rs.getString("priority"),rs.getString("status"),
                rs.getObject("assigned_admin_id",UUID.class),rs.getLong("version"),
                rs.getTimestamp("created_at").toInstant(),rs.getTimestamp("updated_at").toInstant()),
            status,status,priority,priority,assignedAdmin,assignedAdmin,size,(long)page*size);
        return new TicketPage(items,page,size,total);
    }

    public TicketPage customerList(SessionGrant actor,int page,int size) {
        validatePage(page,size);
        long total=jdbc.queryForObject("SELECT count(*) FROM platform.support_tickets WHERE account_id=?",Long.class,actor.accountId());
        List<Ticket> items=jdbc.query("""
            SELECT id,account_id,company_id,subject,category,description,priority,status,assigned_admin_id,version,created_at,updated_at
            FROM platform.support_tickets WHERE account_id=? ORDER BY updated_at DESC,id DESC LIMIT ? OFFSET ?
            """,(rs,n)->new Ticket(rs.getObject("id",UUID.class),rs.getObject("account_id",UUID.class),
                rs.getObject("company_id",UUID.class),rs.getString("subject"),rs.getString("category"),
                rs.getString("description"),rs.getString("priority"),rs.getString("status"),
                rs.getObject("assigned_admin_id",UUID.class),rs.getLong("version"),
                rs.getTimestamp("created_at").toInstant(),rs.getTimestamp("updated_at").toInstant()),
            actor.accountId(),size,(long)page*size);
        return new TicketPage(items,page,size,total);
    }

    @Transactional
    public void updateStatus(PlatformSessionContext session,UUID ticketId,long expectedVersion,String status,UUID stepUpId) {
        platformAuthorization.require(session,new Permission("platform.support.manage"));
        if(stepUpId==null) throw new IllegalArgumentException("Step-up is required");
        validateOptionalStatus(status);
        boolean updated=Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.change_support_ticket_status(?,?,?,?,?,?,?,?,?)
            """,Boolean.class,session.sessionId(),session.accountId(),session.sessionBindingDigest(),
            session.hostname(),ticketId,expectedVersion,status,stepUpId,
            java.util.UUID.randomUUID()));
        if(!updated) throw new IllegalStateException("Support status change denied");
    }

    @Transactional
    public void assign(PlatformSessionContext session,UUID ticketId,long expectedVersion,UUID assignedAdmin) {
        platformAuthorization.require(session,new Permission("platform.support.manage"));
        Boolean eligible=jdbc.queryForObject("""
            SELECT EXISTS(
              SELECT 1 FROM platform.platform_account_roles par
              JOIN platform.authorization_role_permissions rp
                ON rp.scope='PLATFORM' AND rp.role_code=par.role_code
              WHERE par.account_id=? AND par.active=true
                AND rp.permission_code='platform.support.manage')
            """,Boolean.class,assignedAdmin);
        if(!Boolean.TRUE.equals(eligible)) throw new IllegalArgumentException("Assigned account is not eligible");
        boolean updated=Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.assign_support_ticket(?,?,?,?,?,?,?)
            """,Boolean.class,session.sessionId(),session.accountId(),session.sessionBindingDigest(),
            session.hostname(),ticketId,expectedVersion,assignedAdmin));
        if(!updated) throw new IllegalStateException("Support ticket changed concurrently");
    }

    @Transactional
    public UUID reply(PlatformSessionContext session,UUID ticketId,long expectedVersion,String visibility,String message) {
        platformAuthorization.require(session,new Permission("platform.support.manage"));
        if(!Set.of("CUSTOMER","INTERNAL").contains(visibility)) throw new IllegalArgumentException("Invalid visibility");
        validateText(message,1,5000,"message");
        if("INTERNAL".equals(visibility)) platformAuthorization.require(session,new Permission("platform.support.notes"));
        UUID reply=jdbc.queryForObject("""
            SELECT platform.add_support_reply(?,?,?,?,?,?,?,?)
            """,UUID.class,session.sessionId(),session.accountId(),session.sessionBindingDigest(),
            session.hostname(),ticketId,expectedVersion,visibility,message.strip());
        return reply;
    }

    public List<Reply> replies(PlatformSessionContext session, UUID ticketId) {
        platformAuthorization.require(session,new Permission("platform.support.read"));
        boolean notes=platformAuthorization.permits(session,new Permission("platform.support.notes"));
        Boolean supportOfficerOnly=jdbc.queryForObject("""
            SELECT EXISTS(SELECT 1 FROM platform.platform_account_roles par
              WHERE par.account_id=? AND par.active AND par.role_code='PLATFORM_SUPPORT_OFFICER')
              AND NOT EXISTS(SELECT 1 FROM platform.platform_account_roles privileged
                WHERE privileged.account_id=? AND privileged.active
                  AND privileged.role_code IN ('PLATFORM_SUPER_ADMIN','PLATFORM_ADMIN'))
            """,Boolean.class,session.accountId(),session.accountId());
        if(Boolean.TRUE.equals(supportOfficerOnly)
            && jdbc.queryForObject("SELECT count(*) FROM platform.support_tickets WHERE id=? AND assigned_admin_id=?",
                Long.class,ticketId,session.accountId())==0L) {
            throw new com.saaserp.erp.platform.authorization.application.AuthorizationService.AuthorizationDenied();
        }
        return jdbc.query("""
            SELECT id,author_id,visibility,message,created_at FROM platform.support_ticket_replies
            WHERE ticket_id=? AND (? OR visibility='CUSTOMER')
            ORDER BY created_at,id
            """,(rs,n)->new Reply(rs.getObject("id",UUID.class),rs.getObject("author_id",UUID.class),
                rs.getString("visibility"),rs.getString("message"),rs.getTimestamp("created_at").toInstant()),
            ticketId,notes);
    }

    @Transactional
    public UUID customerReply(SessionGrant actor,UUID ticketId,long expectedVersion,String message) {
        validateText(message,1,5000,"message");
        UUID reply=jdbc.queryForObject("""
            SELECT platform.customer_support_reply(?,?,?,?,?,?)
            """,UUID.class,actor.id(),actor.accountId(),actor.hostname(),ticketId,expectedVersion,message.strip());
        return reply;
    }

    public List<Reply> customerReplies(SessionGrant actor,UUID ticketId) {
        return jdbc.query("""
            SELECT r.id,r.author_id,r.visibility,r.message,r.created_at
            FROM platform.support_ticket_replies r
            JOIN platform.support_tickets t ON t.id=r.ticket_id
            WHERE r.ticket_id=? AND t.account_id=? AND r.visibility='CUSTOMER'
            ORDER BY r.created_at,r.id
            """,(rs,n)->new Reply(rs.getObject("id",UUID.class),rs.getObject("author_id",UUID.class),
                rs.getString("visibility"),rs.getString("message"),rs.getTimestamp("created_at").toInstant()),
            ticketId,actor.accountId());
    }

    private static boolean validTransition(String current,String next) {
        return switch(current) {
            case "OPEN","IN_PROGRESS","WAITING_FOR_CUSTOMER","RESOLVED" ->
                switch(next) { case "IN_PROGRESS","WAITING_FOR_CUSTOMER","RESOLVED","CLOSED" -> true; default -> false; };
            default -> false;
        };
    }
    private static void validateOptionalStatus(String status) {
        if(status!=null&&!Set.of("OPEN","IN_PROGRESS","WAITING_FOR_CUSTOMER","RESOLVED","CLOSED").contains(status)) throw new IllegalArgumentException("Invalid status");
    }
    private static void validatePage(int page,int size) { if(page<0||size<1||size>100) throw new IllegalArgumentException("Invalid page"); }
    private static void validateText(String value,int min,int max,String name) { if(value==null||value.strip().length()<min||value.strip().length()>max) throw new IllegalArgumentException("Invalid "+name); }
    private static String allow(String value,Set<String> allowed,String name) {
        if(value==null||!allowed.contains(value.toUpperCase(Locale.ROOT))) throw new IllegalArgumentException("Invalid "+name);
        return value.toUpperCase(Locale.ROOT);
    }

    public record Ticket(UUID id,UUID accountId,UUID companyId,String subject,String category,String description,
        String priority,String status,UUID assignedAdminId,long version,Instant createdAt,Instant updatedAt) {}
    public record Reply(UUID id,UUID authorId,String visibility,String message,Instant createdAt) {}
    public record TicketPage(List<Ticket> items,int page,int size,long totalElements) {}
}
