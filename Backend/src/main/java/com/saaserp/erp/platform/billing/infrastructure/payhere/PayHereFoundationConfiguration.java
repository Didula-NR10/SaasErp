package com.saaserp.erp.platform.billing.infrastructure.payhere;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PayHereProperties.class)
public class PayHereFoundationConfiguration {
    @Bean
    @ConditionalOnProperty(name = "app.billing.payhere.checkout-enabled", havingValue = "true")
    PayHereHostedPaymentProvider payHereHostedPaymentProvider(PayHereProperties properties, PayHereChecksum checksum) {
        return new PayHereHostedPaymentProvider(properties,checksum);
    }

    @Bean
    @ConditionalOnProperty(name = "app.billing.payhere.enabled", havingValue = "true")
    PayHereChecksum payHereChecksum(PayHereProperties properties,
            @Value("${app.runtime.environment:production}") String runtimeEnvironment) {
        if (properties.mode() != PayHereProperties.Mode.SANDBOX
                || !("development".equals(runtimeEnvironment) || "test".equals(runtimeEnvironment))) {
            throw new IllegalStateException(
                "PayHere foundation is restricted to sandbox in development/test; production gates remain open");
        }
        return new PayHereChecksum(properties);
    }
}
