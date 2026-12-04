package com.saaserp.erp.platform.billing.infrastructure;

import com.saaserp.erp.platform.billing.application.PaymentReconciliationRepository;
import com.saaserp.erp.platform.billing.application.PaymentRetrieval;
import com.saaserp.erp.platform.audit.application.CorrelationIdContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JdbcPaymentReconciliationRepository implements PaymentReconciliationRepository {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public JdbcPaymentReconciliationRepository(JdbcTemplate jdbc,ObjectMapper json){this.jdbc=jdbc;this.json=json;}
    @Override public Optional<Claim> claim(UUID worker,String merchantId) {
        return jdbc.query("SELECT * FROM billing.claim_payhere_reconciliation(?,?)",(rs,row)->new Claim(
            rs.getObject("attempt_id",UUID.class),worker,rs.getObject("lease_token",UUID.class),rs.getLong("revision"),
            rs.getString("order_reference")),worker,merchantId).stream().findFirst();
    }
    @Override public boolean acquireMerchantRequest(String merchantId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT billing.acquire_payhere_merchant_request(?)",Boolean.class,merchantId));
    }
    @Override public String complete(Claim claim,PaymentRetrieval.Result result) {
        String records=json.writeValueAsString(result.transactions());
        String digest;
        try {
            digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
                json.writeValueAsString(List.of(result.merchantId(),result.environment(),result.outcome(),result.transactions()))
                    .getBytes(StandardCharsets.UTF_8)));
        } catch(NoSuchAlgorithmException impossible){throw new IllegalStateException("Checksum unavailable");}
        return JdbcBillingRepository.retryRolledBackStatement(()->jdbc.queryForObject("""
            SELECT billing.complete_payhere_reconciliation(?,?,?,?,?,?,?,?::jsonb,?,?)
            """,String.class,claim.attemptId(),claim.worker(),claim.leaseToken(),claim.revision(),result.merchantId(),
            result.environment(),result.outcome(),records,digest,CorrelationIdContext.current()));
    }
}
