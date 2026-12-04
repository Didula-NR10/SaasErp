package com.saaserp.erp.platform.billing.infrastructure.payhere;

import com.saaserp.erp.platform.billing.application.PaymentGateway;
import com.saaserp.erp.platform.billing.application.PaymentEventAuthenticator;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.util.Arrays;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import static org.assertj.core.api.Assertions.*;

@ExtendWith(OutputCaptureExtension.class)
class PayHereConfigurationTest {
    private static final String SECRET = "stage04a-synthetic-secret";
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(PayHereFoundationConfiguration.class);

    private ApplicationContextRunner enabled() {
        return runner.withPropertyValues("app.runtime.environment=test",
            "app.billing.payhere.enabled=true", "app.billing.payhere.mode=SANDBOX",
            "app.billing.payhere.merchant-id=1000000", "app.billing.payhere.merchant-secret=" + SECRET);
    }
    @Test void disabledProviderStartsWithoutCredentialsOrGateway() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(PayHereProperties.class).enabled()).isFalse();
            assertThat(context).doesNotHaveBean(PayHereChecksum.class);
            assertThat(context).doesNotHaveBean(PaymentGateway.class);
        });
    }
    @Test void enabledProviderRejectsMissingCredentials() {
        for (String key : Arrays.asList("merchant-id", "merchant-secret")) {
            enabled().withPropertyValues("app.billing.payhere." + key + "=")
                .run(context -> assertThat(context).hasFailed());
        }
        runner.withPropertyValues("app.runtime.environment=test", "app.billing.payhere.enabled=true")
            .run(context -> assertThat(context).hasFailed());
    }
    @Test void invalidConfigurationFailsWithoutEchoingCredentials(CapturedOutput output) {
        enabled().withPropertyValues("app.billing.payhere.merchant-id=not-a-merchant",
                "app.billing.payhere.merchant-secret= " + SECRET)
            .run(context -> {
                assertThat(context).hasFailed();
                StringWriter errors = new StringWriter();
                context.getStartupFailure().printStackTrace(new PrintWriter(errors));
                assertThat(errors.toString()).doesNotContain(SECRET, "not-a-merchant");
            });
        assertThat(output.getAll()).doesNotContain(SECRET);
        enabled().withPropertyValues("app.billing.payhere.mode=UNKNOWN")
            .run(context -> assertThat(context).hasFailed());
    }
    @Test void sandboxEndpointIsFixedAndFoundationHasNoPaymentGatewayOrEventAuthenticator() {
        enabled().run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(PayHereProperties.class).checkoutEndpoint())
                .isEqualTo(URI.create("https://sandbox.payhere.lk/pay/checkout"));
            assertThat(context).hasSingleBean(PayHereChecksum.class);
            assertThat(context).doesNotHaveBean(PaymentGateway.class);
            assertThat(context).doesNotHaveBean(PaymentEventAuthenticator.class);
        });
    }
    @Test void liveEndpointMetadataIsCorrectWhileEnabledLiveRemainsBlocked() {
        assertThat(PayHereProperties.Mode.LIVE.checkoutEndpoint())
            .isEqualTo(URI.create("https://www.payhere.lk/pay/checkout"));
        enabled().withPropertyValues("app.billing.payhere.mode=LIVE")
            .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("app.billing.payhere.mode=LIVE").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(PayHereChecksum.class);
        });
    }
    @Test void sandboxCredentialsCannotEnableTheProductionRuntime() {
        enabled().withPropertyValues("app.runtime.environment=production")
            .run(context -> assertThat(context).hasFailed());
        enabled().withPropertyValues("app.runtime.environment=unknown")
            .run(context -> assertThat(context).hasFailed());
        enabled().withPropertyValues("app.runtime.environment=development")
            .run(context -> assertThat(context).hasNotFailed());
    }
    @Test void untrustedEndpointOverridesAreRejected() {
        for (String endpoint : Arrays.asList("http://sandbox.payhere.lk/pay/checkout",
                "https://sandbox.payhere.lk.attacker.test/pay/checkout",
                "https://www.payhere.lk/pay/checkout", "https://sandbox.payhere.lk/pay/checkout?redirect=bad",
                "https://sandbox.payhere.lk/pay/checkout/", "https://user@sandbox.payhere.lk/pay/checkout")) {
            enabled().withPropertyValues("app.billing.payhere.checkout-endpoint=" + endpoint)
                .run(context -> assertThat(context).hasFailed());
        }
        enabled().withPropertyValues("app.billing.payhere.checkout-endpoint=https://sandbox.payhere.lk/pay/checkout")
            .run(context -> assertThat(context).hasNotFailed());
    }
    @Test void configuredRedirectsAreFixedHttpsWithoutUserInfoQueryOrFragment() {
        enabled().withPropertyValues("app.billing.payhere.notify-url=https://billing.example.invalid/notify",
                "app.billing.payhere.return-url=https://portal.example.invalid/return",
                "app.billing.payhere.cancel-url=https://portal.example.invalid/cancel")
            .run(context -> {
                assertThat(context).hasNotFailed();
                var properties = context.getBean(PayHereProperties.class);
                assertThat(properties.notifyUrl()).isEqualTo(URI.create("https://billing.example.invalid/notify"));
                assertThat(properties.returnUrl()).isEqualTo(URI.create("https://portal.example.invalid/return"));
                assertThat(properties.cancelUrl()).isEqualTo(URI.create("https://portal.example.invalid/cancel"));
            });
        for (String key : Arrays.asList("notify-url", "return-url", "cancel-url")) {
            for (String invalid : Arrays.asList("http://example.invalid/notify", "//example.invalid/path",
                    "https://user:password@example.invalid/path", "https://example.invalid/path?token=bad",
                    "https://example.invalid/path#fragment", "https://example.invalid/a/../notify",
                    "https://example.invalid:8080/notify", "malformed url")) {
                enabled().withPropertyValues("app.billing.payhere." + key + "=" + invalid)
                    .run(context -> assertThat(context).hasFailed());
            }
        }
    }
    @Test void configurationDiagnosticsRedactCredentialsAndProvideNoPublicSecretAccessor() {
        enabled().run(context -> {
            var properties = context.getBean(PayHereProperties.class);
            assertThat(properties.toString()).doesNotContain(SECRET, "1000000").contains("REDACTED");
            assertThat(Arrays.stream(PayHereProperties.class.getMethods()).map(java.lang.reflect.Method::getName))
                .doesNotContain("merchantSecret", "getMerchantSecret");
        });
    }
    @Test void packagedDefaultsDisableProviderAndNeverShowActuatorConfigurationValues() throws Exception {
        Properties properties = new Properties();
        try (var stream = getClass().getResourceAsStream("/application.properties")) {
            assertThat(stream).isNotNull();
            properties.load(stream);
        }
        assertThat(properties.getProperty("app.billing.payhere.enabled")).isEqualTo("${PAYHERE_ENABLED:false}");
        assertThat(properties.getProperty("app.billing.payhere.mode")).isEqualTo("${PAYHERE_MODE:SANDBOX}");
        assertThat(properties.getProperty("app.billing.payhere.merchant-secret"))
            .isEqualTo("${PAYHERE_MERCHANT_SECRET:}");
        assertThat(properties.getProperty("management.endpoints.web.exposure.include")).isEqualTo("health,info");
        assertThat(properties.getProperty("management.endpoint.env.show-values")).isEqualTo("never");
        assertThat(properties.getProperty("management.endpoint.configprops.show-values")).isEqualTo("never");
        assertThat(properties.toString()).doesNotContain(SECRET);
    }
}
