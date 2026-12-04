package com.saaserp.erp.platform.billing.infrastructure.payhere;

import com.saaserp.erp.platform.billing.application.HostedPaymentProvider;
import com.saaserp.erp.platform.billing.domain.BillingPaymentAttempt;
import com.saaserp.erp.platform.billing.domain.PaymentAttemptState;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PayHereHostedPaymentProviderTest {
    private static final String SECRET="stage04a-synthetic-secret";
    private static PayHereHostedPaymentProvider provider(String notify) {
        var properties=new PayHereProperties(true,PayHereProperties.Mode.SANDBOX,"1000000",SECRET,null,
            notify,"https://portal.example.invalid/return","https://portal.example.invalid/cancel");
        return new PayHereHostedPaymentProvider(properties,new PayHereChecksum(properties));
    }
    @Test void hostedCheckoutUsesReservedTermsAndOnlyRequiredPublicFields() {
        var provider=provider("https://billing.example.invalid"+HostedPaymentProvider.NOTIFY_PATH);
        var contact=new HostedPaymentProvider.Contact("Test","Owner","owner@example.invalid","+94112345678",
            "Synthetic address","Colombo","Sri Lanka");
        var attempt=new BillingPaymentAttempt(UUID.randomUUID(),UUID.randomUUID(),1,"PAYHERE","SANDBOX",
            "ph-"+UUID.randomUUID(),new BigDecimal("123.45"),"LKR",PaymentAttemptState.PENDING,1,
            Instant.parse("2026-12-01T00:00:00Z"),Instant.parse("2026-12-01T00:15:00Z"));
        var form=provider.checkout(attempt,contact);
        assertThat(form.action()).isEqualTo("https://sandbox.payhere.lk/pay/checkout");
        assertThat(form.fields()).containsEntry("amount","123.45").containsEntry("currency","LKR")
            .containsEntry("order_id",attempt.providerOrderReference()).hasSize(16);
        assertThat(form.fields().keySet()).doesNotContain("merchant_secret","payment_id","custom_1","card_no");
        assertThat(form.toString()+provider.toString()+contact.toString()).doesNotContain(SECRET,"Synthetic address");
    }
    @Test void parserRejectsDuplicatesInvalidUtf8AndUnboundedOrAmbiguousInput() {
        for(String malformed:new String[]{"", "a=1&a=2", "a=1&%61=2", "a=%FF", "a=%C0%AF", "a=%ZZ",
                "a=%0D%0A", "=value", "a", "a=1&", "a="+"x".repeat(2049),"x=1&".repeat(33)}) {
            assertThatThrownBy(()->PayHereHostedPaymentProvider.parse(malformed.getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(()->PayHereHostedPaymentProvider.parse(new byte[16_385]))
            .isInstanceOf(IllegalArgumentException.class);
    }
    @Test void parserPreservesFormTextAndMultiplicityWithoutAcceptingDuplicateKeys() {
        assertThat(PayHereHostedPaymentProvider.parse("status_message=Pending+payment&custom_1=%C3%A9"
            .getBytes(StandardCharsets.US_ASCII))).containsEntry("status_message",java.util.List.of("Pending payment"))
            .containsEntry("custom_1",java.util.List.of("é"));
    }
    @Test void fixedNotifyRouteAndCompleteTrustedUrlConfigurationAreRequired() {
        assertThatThrownBy(()->provider("https://billing.example.invalid/wrong"))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(()->provider(null)).isInstanceOf(IllegalStateException.class);
    }
    @Test void contactAndAttemptIdentityFailClosedWithoutAllowingLive() {
        assertThatThrownBy(()->new HostedPaymentProvider.Contact("<script>","Owner","owner@example.invalid",
            "+94112345678","Address","City","Country")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->new BillingPaymentAttempt(UUID.randomUUID(),UUID.randomUUID(),1,"PAYHERE","LIVE",
            "ph-"+UUID.randomUUID(),new BigDecimal("123.45"),"LKR",PaymentAttemptState.PENDING,1,
            Instant.now(),Instant.now().plusSeconds(900))).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void checkoutConfigurationFailsWithoutEnabledFoundationOrCompleteUrls() {
        var runner=new org.springframework.boot.test.context.runner.ApplicationContextRunner()
            .withUserConfiguration(PayHereFoundationConfiguration.class);
        runner.withPropertyValues("app.billing.payhere.checkout-enabled=true")
            .run(context->assertThat(context).hasFailed());
        runner.withPropertyValues("app.billing.payhere.checkout-enabled=true","app.billing.payhere.enabled=true",
                "app.runtime.environment=test","app.billing.payhere.mode=SANDBOX",
                "app.billing.payhere.merchant-id=1000000","app.billing.payhere.merchant-secret="+SECRET)
            .run(context->assertThat(context).hasFailed());
    }

    @Test void contactAcceptsSupportedEmailShapes() {
        for (String email : new String[]{"owner@example.invalid", "first.last+tag@sub.example.invalid",
                "a@b.c", "a..b@example.invalid", "a.@example.invalid"}) {
            var contact = new HostedPaymentProvider.Contact("Test", "Owner", email, "+94112345678",
                    "Address", "City", "Country");
            assertThat(contact.email()).isEqualTo(email);
        }
    }

    @Test void contactRejectsMalformedEmailShapes() {
        for (String email : new String[]{"owner.example.invalid", "@example.invalid", "owner@",
                "owner@@example.invalid", "owner@example", "owner@.example.invalid",
                "owner@example.invalid.", "owner@example..invalid", "ow ner@example.invalid",
                "owner@exam ple.invalid", "owner@exam\u2003ple.invalid"}) {
            assertThatThrownBy(() -> new HostedPaymentProvider.Contact("Test", "Owner", email, "+94112345678",
                    "Address", "City", "Country"))
                    .as("Malformed contact email must be rejected")
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

}
