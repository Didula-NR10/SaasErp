package com.saaserp.erp.platform.identity.infrastructure;

import com.saaserp.erp.platform.identity.application.PlatformAuthenticatorMetadataState;
import java.time.LocalDate;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcPlatformAuthenticatorMetadataState implements PlatformAuthenticatorMetadataState {
    private final JdbcTemplate jdbc;

    public JdbcPlatformAuthenticatorMetadataState(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean accept(int blobNumber, LocalDate nextUpdate, String signatureDigest, String trustAnchorDigest) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
            SELECT platform.accept_platform_authenticator_metadata(?,?,?,?)
            """, Boolean.class, blobNumber, java.sql.Date.valueOf(nextUpdate), signatureDigest, trustAnchorDigest));
    }
}
