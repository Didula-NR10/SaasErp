package com.saaserp.erp.config;

import com.saaserp.erp.platform.billing.application.PaymentGateway;
import com.saaserp.erp.platform.billing.infrastructure.HmacPaymentEventAuthenticator;
import com.saaserp.erp.platform.billing.infrastructure.SimulatorPaymentGateway;
import java.io.IOException;
import java.util.Properties;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

class BillingSimulatorConfigurationTest {
    private static final java.security.SecureRandom TEST_RANDOM = new java.security.SecureRandom();
    private static final String TEST_KEY = testKey();

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(SimulatorTestConfiguration.class);

    private static String testKey() {
        byte[] key=new byte[32];
        TEST_RANDOM.nextBytes(key);
        String encoded=java.util.Base64.getEncoder().encodeToString(key);
        java.util.Arrays.fill(key,(byte)0);
        return encoded;
    }

    @Test
    void simulatorIsAbsentByDefault() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(PaymentGateway.class);
            assertThat(context).doesNotHaveBean(HmacPaymentEventAuthenticator.class);
        });
    }

    @Test
    void packagedApplicationDefaultsRequireExplicitEnvironmentInjectedSimulatorSettings()
            throws IOException {
        Properties properties=new Properties();
        try(var packagedProperties=getClass().getResourceAsStream("/application.properties")) {
            assertThat(packagedProperties).isNotNull();
            properties.load(packagedProperties);
        }
        assertThat(properties.getProperty("app.runtime.environment"))
            .isEqualTo("${APP_RUNTIME_ENVIRONMENT:production}");
        assertThat(properties.getProperty("app.billing.simulator.enabled"))
            .isEqualTo("${BILLING_SIMULATOR_ENABLED:false}");
        assertThat(properties.getProperty("app.billing.simulator.hmac-key"))
            .isEqualTo("${BILLING_SIMULATOR_HMAC_KEY:}");
        assertThat(properties.toString()).doesNotContain(TEST_KEY);
    }

    @Test
    void approvedDevelopmentAndTestConfigurationsEnableOnlyTheirMatchingEnvironment() {
        for (String[] values : new String[][] {
                {"development", "DEVELOPMENT"},
                {"test", "TEST"}}) {
            runner.withPropertyValues(
                    "app.billing.simulator.enabled=true",
                    "app.runtime.environment=" + values[0],
                    "app.billing.simulator.environment=" + values[1],
                    "app.billing.simulator.key-id=test-key",
                    "app.billing.simulator.hmac-key=" + TEST_KEY)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(PaymentGateway.class);
                    assertThat(context.getBean(PaymentGateway.class))
                        .isInstanceOf(SimulatorPaymentGateway.class);
                });
        }
    }

    @Test
    void productionAndContradictoryEnvironmentConfigurationsFailClosed() {
        runner.withPropertyValues(
                "app.billing.simulator.enabled=true",
                "app.runtime.environment=production",
                "app.billing.simulator.environment=TEST",
                "app.billing.simulator.key-id=test-key",
                "app.billing.simulator.hmac-key=" + TEST_KEY)
            .run(context -> assertThat(context).hasFailed());

        runner.withPropertyValues(
                "app.billing.simulator.enabled=true",
                "app.runtime.environment=test",
                "app.billing.simulator.environment=DEVELOPMENT",
                "app.billing.simulator.key-id=test-key",
                "app.billing.simulator.hmac-key=" + TEST_KEY)
            .run(context -> assertThat(context).hasFailed());
    }

    @TestConfiguration(proxyBeanMethods = false)
    @Import({
        BillingSimulatorConfiguration.class,
        HmacPaymentEventAuthenticator.class,
        SimulatorPaymentGateway.class
    })
    static class SimulatorTestConfiguration {
        @Bean
        Clock simulatorTestClock() {
            return Clock.systemUTC();
        }

        @Bean
        ObjectMapper simulatorTestObjectMapper() {
            return new ObjectMapper();
        }
    }
}
