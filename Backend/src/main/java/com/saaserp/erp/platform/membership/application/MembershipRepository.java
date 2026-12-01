package com.saaserp.erp.platform.membership.application;

import com.saaserp.erp.platform.identity.domain.SessionGrant;
import com.saaserp.erp.platform.membership.domain.MembershipStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MembershipRepository {
    record Invitation(UUID id, String email, String status, Instant expiresAt) { }
    record Member(UUID accountId, String email, String role, MembershipStatus status,
                  boolean mfaRequired, boolean mfaEnrolled) { }
    record Counts(long active, long pendingEnrollment, long suspended, long removed, long pendingInvitations) { }
    record Page<T>(List<T> items, int page, int size, long totalElements, Counts counts) { }

    Optional<Invitation> findInvitationByIdempotency(UUID companyId, UUID actorId, String digest);
    UUID createInvitation(SessionGrant actor, UUID id, String email, String tokenDigest,
            String idempotencyDigest, String encryptedDelivery);
    boolean revokeInvitation(SessionGrant actor, UUID id);
    boolean acceptInvitation(String tokenDigest, UUID accountId, long accountVersion, String hostname);
    Page<Member> members(UUID companyId, String search, MembershipStatus status, String role, int page, int size);
    Page<Invitation> invitations(UUID companyId, String search, int page, int size);
    Optional<MembershipStatus> status(UUID companyId, UUID accountId);
    boolean transition(SessionGrant actor, UUID target, String expected, String requested,
            String operation, UUID approvalId, String digest);
}
