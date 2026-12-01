package com.saaserp.erp.config;

import com.saaserp.erp.platform.identity.application.PlatformAuthenticatorMetadataState;
import com.saaserp.erp.platform.identity.application.PlatformAuthenticatorTrust;
import com.saaserp.erp.platform.identity.infrastructure.JdbcPlatformAuthenticatorMetadataState;
import com.saaserp.erp.platform.identity.infrastructure.PlatformAuthenticatorTrustConfiguration;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.anchor.TrustAnchorRepository;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
public class PlatformAuthenticatorConfiguration {
    @Bean
    PlatformAuthenticatorMetadataState platformAuthenticatorMetadataState(JdbcTemplate jdbc) {
        return new JdbcPlatformAuthenticatorMetadataState(jdbc);
    }

    @Bean
    PlatformAuthenticatorTrustConfiguration platformAuthenticatorTrustConfiguration(
            PlatformAuthenticatorMetadataState metadataState, Clock securityClock,
            @Value("${app.security.platform-webauthn.mds-root-certificate:}") String rootCertificatePath) {
        return PlatformAuthenticatorTrustConfiguration.create(rootCertificatePath, metadataState, securityClock);
    }

    @Bean
    PlatformAuthenticatorTrust platformAuthenticatorTrust(PlatformAuthenticatorTrustConfiguration configuration) {
        return configuration.policy();
    }

    @Bean
    TrustAnchorRepository platformAuthenticatorTrustAnchors(
            PlatformAuthenticatorTrustConfiguration configuration) {
        return configuration.trustAnchors();
    }

    @Bean
    WebAuthnManager platformAdministratorWebAuthnManager(PlatformAuthenticatorTrustConfiguration configuration) {
        return configuration.webAuthnManager();
    }
}
