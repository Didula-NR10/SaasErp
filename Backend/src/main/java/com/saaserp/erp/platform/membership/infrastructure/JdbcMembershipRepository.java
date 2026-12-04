package com.saaserp.erp.platform.membership.infrastructure;

import com.saaserp.erp.platform.audit.application.CorrelationIdContext;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.membership.application.MembershipRepository;
import com.saaserp.erp.platform.membership.domain.MembershipStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcMembershipRepository implements MembershipRepository {
    private final JdbcTemplate jdbc;

    public JdbcMembershipRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override public Optional<Invitation> findInvitationByIdempotency(UUID company, UUID actor, String digest) {
        return jdbc.query("""
            SELECT id,target_email,status,expires_at FROM platform.company_invitations
            WHERE company_id=? AND inviter_account_id=? AND idempotency_digest=?
            """, (rs, row) -> invitation(rs), company, actor, digest).stream().findFirst();
    }

    @Override public UUID createInvitation(SessionGrant actor, UUID id, String email, String tokenDigest,
            String idempotencyDigest, String encryptedDelivery) {
        bindCorrelation();
        return jdbc.query("""
            SELECT platform.create_company_invitation(?,?,?,?,?,?,?,?,?,?)
            """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null,
            id, actor.id(), actor.accountId(), actor.companyId(), actor.hostname(), email, tokenDigest,
            idempotencyDigest, encryptedDelivery, CorrelationIdContext.current());
    }

    @Override public boolean revokeInvitation(SessionGrant actor, UUID id) {
        bindCorrelation();
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.revoke_company_invitation(?,?,?,?,?,?)
            """, Boolean.class, actor.id(), actor.accountId(), actor.companyId(), actor.hostname(),
            id, CorrelationIdContext.current()));
    }

    @Override public boolean acceptInvitation(String digest, UUID account, long accountVersion, String hostname) {
        bindCorrelation();
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.accept_company_invitation(?,?,?,?,?)
            """, Boolean.class, digest, account, accountVersion, hostname, CorrelationIdContext.current()));
    }

    @Override public Page<Member> members(UUID company, String search, MembershipStatus status,
            String role, int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE m.company_id=?");
        var args = new java.util.ArrayList<Object>();
        args.add(company);
        if (status != null) {
            where.append(" AND m.membership_status=?");
            args.add(status.name());
        }
        if (role != null) {
            where.append(" AND m.auth_role=?");
            args.add(role);
        }
        if (search != null && !search.isBlank()) {
            where.append(" AND a.normalized_email LIKE ?");
            args.add("%" + search.toLowerCase(java.util.Locale.ROOT) + "%");
        }
        Long total = jdbc.queryForObject("""
            SELECT count(*) FROM platform.company_memberships m
            JOIN platform.accounts a ON a.id=m.account_id
            """ + where, Long.class, args.toArray());
        args.add(size);
        args.add(page * size);
        List<Member> items = jdbc.query("""
            SELECT a.id,a.normalized_email,m.auth_role,m.membership_status,m.mfa_required,m.mfa_enrolled
            FROM platform.company_memberships m
            JOIN platform.accounts a ON a.id=m.account_id
            """ + where + " ORDER BY a.normalized_email,m.account_id LIMIT ? OFFSET ?",
            (rs, row) -> member(rs), args.toArray());
        Counts counts = counts(company);
        return new Page<>(items, page, size, total == null ? 0 : total, counts);
    }

    @Override public Page<Invitation> invitations(UUID company, String search, int page, int size) {
        boolean searched = search != null && !search.isBlank();
        var args = new java.util.ArrayList<Object>();
        args.add(company);
        if (searched) {
            args.add("%" + search.toLowerCase(java.util.Locale.ROOT) + "%");
        }
        String countSql = searched
            ? "SELECT count(*) FROM platform.company_invitations WHERE company_id=? AND status='PENDING' AND clock_timestamp()<expires_at AND target_email LIKE ?"
            : "SELECT count(*) FROM platform.company_invitations WHERE company_id=? AND status='PENDING' AND clock_timestamp()<expires_at";
        Long total = jdbc.queryForObject(countSql, Long.class, args.toArray());
        args.add(size);
        args.add(page * size);
        String listSql = searched
            ? "SELECT id,target_email,status,expires_at FROM platform.company_invitations WHERE company_id=? AND status='PENDING' AND clock_timestamp()<expires_at AND target_email LIKE ? ORDER BY created_at DESC,id LIMIT ? OFFSET ?"
            : "SELECT id,target_email,status,expires_at FROM platform.company_invitations WHERE company_id=? AND status='PENDING' AND clock_timestamp()<expires_at ORDER BY created_at DESC,id LIMIT ? OFFSET ?";
        List<Invitation> items = jdbc.query(listSql,
            (rs, row) -> invitation(rs), args.toArray());
        Counts counts = counts(company);
        return new Page<>(items, page, size, total == null ? 0 : total, counts);
    }

    @Override public Optional<MembershipStatus> status(UUID company, UUID account) {
        return jdbc.query("""
            SELECT membership_status FROM platform.company_memberships
            WHERE company_id=? AND account_id=?
            """, (rs, row) -> MembershipStatus.valueOf(rs.getString(1)), company, account)
            .stream().findFirst();
    }

    @Override public boolean transition(SessionGrant actor, UUID target, String expected, String requested,
            String operation, UUID approvalId, String digest) {
        bindCorrelation();
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.transition_company_membership(?,?,?,?,?,?,?,?,?,?,?)
            """, Boolean.class, actor.id(), actor.accountId(), actor.companyId(), actor.hostname(), target,
            expected, requested, operation, approvalId, digest, CorrelationIdContext.current()));
    }

    private Counts counts(UUID company) {
        long[] memberCounts = jdbc.queryForObject("""
            SELECT count(*) FILTER(WHERE membership_status='ACTIVE'),
                   count(*) FILTER(WHERE membership_status='PENDING_ENROLLMENT'),
                   count(*) FILTER(WHERE membership_status='SUSPENDED'),
                   count(*) FILTER(WHERE membership_status='REMOVED')
            FROM platform.company_memberships WHERE company_id=?
            """, (rs, row) -> new long[] {rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)}, company);
        Long invitations = jdbc.queryForObject("""
            SELECT count(*) FROM platform.company_invitations
            WHERE company_id=? AND status='PENDING' AND clock_timestamp()<expires_at
            """, Long.class, company);
        return new Counts(memberCounts[0], memberCounts[1], memberCounts[2], memberCounts[3],
            invitations == null ? 0 : invitations);
    }

    private void bindCorrelation() {
        jdbc.queryForObject("SELECT pg_catalog.set_config('hich.security.correlation_id',?,true)",
            String.class, CorrelationIdContext.current().toString());
    }

    private static Invitation invitation(ResultSet rs) throws SQLException {
        return new Invitation(rs.getObject("id", UUID.class), rs.getString("target_email"),
            rs.getString("status"), rs.getTimestamp("expires_at").toInstant());
    }

    private static Member member(ResultSet rs) throws SQLException {
        return new Member(rs.getObject("id", UUID.class), rs.getString("normalized_email"),
            rs.getString("auth_role"), MembershipStatus.valueOf(rs.getString("membership_status")),
            rs.getBoolean("mfa_required"), rs.getBoolean("mfa_enrolled"));
    }
}
