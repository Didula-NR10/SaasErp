package com.saaserp.erp.platform.billing.application;

import com.saaserp.erp.platform.audit.application.SecurityAudit;
import com.saaserp.erp.platform.audit.application.SecurityAuditEvent;
import com.saaserp.erp.platform.authorization.application.AuthorizationService;
import com.saaserp.erp.platform.authorization.domain.Permission;
import com.saaserp.erp.platform.billing.domain.BillingPaymentAttempt;
import com.saaserp.erp.platform.identity.domain.SessionGrant;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
public class HostedPaymentService {
    private final AuthorizationService authorization;
    private final HostedPaymentRepository repository;
    private final ObjectProvider<HostedPaymentProvider> providers;
    private final SecurityAudit audit;
    private final java.time.Clock clock;
    public HostedPaymentService(AuthorizationService authorization, HostedPaymentRepository repository,
            ObjectProvider<HostedPaymentProvider> providers, SecurityAudit audit, java.time.Clock clock) {
        this.authorization=authorization; this.repository=repository; this.providers=providers; this.audit=audit; this.clock=clock;
    }
    public Checkout initiate(SessionGrant actor, UUID orderId, String key, HostedPaymentProvider.Contact contact) {
        authorization.requireCompany(actor, actor.companyId(), new Permission("company.billing.purchase"));
        if(orderId==null || contact==null) throw new IllegalArgumentException("Invalid checkout");
        var provider=provider();
        String digest=digest(actor.accountId().toString(),actor.companyId().toString(),orderId.toString(),
            provider.providerCode(),provider.environment(),provider.merchantId(),contact.firstName(),
            contact.lastName(),contact.email(),contact.phone(),contact.address(),contact.city(),contact.country());
        var reservation=repository.reserveHosted(actor,orderId,BillingService.digestIdempotencyKey(key),
            digest,provider.environment(),provider.merchantId(),"ph-"+UUID.randomUUID());
        if(reservation.attempt().state()!=com.saaserp.erp.platform.billing.domain.PaymentAttemptState.PENDING
                || !reservation.attempt().expiresAt().isAfter(clock.instant()))
            throw new BillingService.BillingConflict();
        return new Checkout(reservation.attempt(),provider.checkout(reservation.attempt(),contact));
    }
    public HostedPaymentRepository.Receipt accept(byte[] body) {
        var provider=provider();
        final HostedPaymentProvider.Notification notification;
        try { notification=provider.verifyNotification(body); }
        catch(IllegalArgumentException invalid) {
            audit.record(new SecurityAuditEvent(null,null,SecurityAuditEvent.Action.AUTHORIZATION_DENIED,
                SecurityAuditEvent.Target.PAYMENT_ATTEMPT,null,SecurityAuditEvent.Outcome.DENIED));
            throw invalid;
        }
        return repository.receiveHosted(provider.environment(),notification);
    }
    private HostedPaymentProvider provider() {
        var provider=providers.getIfAvailable();
        if(provider==null || !"PAYHERE".equals(provider.providerCode()) || !"SANDBOX".equals(provider.environment()))
            throw new BillingService.BillingUnavailable();
        return provider;
    }
    private static String digest(String... fields) {
        try {
            var md=MessageDigest.getInstance("SHA-256");
            for(String field:fields) {
                byte[] bytes=field.getBytes(StandardCharsets.UTF_8);
                md.update(ByteBuffer.allocate(4).putInt(bytes.length).array()); md.update(bytes);
            }
            return HexFormat.of().formatHex(md.digest());
        } catch(NoSuchAlgorithmException impossible) { throw new IllegalStateException("Checksum unavailable"); }
    }
    public record Checkout(BillingPaymentAttempt attempt, HostedPaymentProvider.Form form) {
        @Override public String toString() { return "HostedCheckout[REDACTED]"; }
    }
}
