package com.saaserp.erp.platform.billing;

import com.saaserp.erp.platform.billing.application.HostedPaymentProvider.Contact;
import com.saaserp.erp.platform.billing.infrastructure.SimulatorPaymentGateway.SignedPaymentEvent;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PaymentEvidenceValueTest {
    @Test void signedEventIsImmutableContentComparableAndRedacted() {
        byte[] bytes = "synthetic-payment-evidence".getBytes(StandardCharsets.UTF_8);
        var event = new SignedPaymentEvent(bytes,"test-key",Instant.EPOCH,"synthetic-signature");
        var equal = new SignedPaymentEvent(bytes.clone(),"test-key",Instant.EPOCH,"synthetic-signature");
        bytes[0] = 0;
        event.payload()[0] = 0;
        assertThat(event).isEqualTo(equal).hasSameHashCodeAs(equal);
        assertThat(event).isNotEqualTo(new SignedPaymentEvent(new byte[]{0},"test-key",Instant.EPOCH,"synthetic-signature"));
        assertThat(event).isNotEqualTo(new SignedPaymentEvent(equal.payload(),"other-key",Instant.EPOCH,"synthetic-signature"));
        assertThat(event.toString()).isEqualTo("SignedPaymentEvent[REDACTED]");
        var empty = new SignedPaymentEvent(null,null,null,null);
        assertThat(empty.payload()).isNull();
        assertThat(empty).isEqualTo(new SignedPaymentEvent(null,null,null,null));
        assertThat(empty.hashCode()).isEqualTo(new SignedPaymentEvent(null,null,null,null).hashCode());
        assertThat(event.equals("unrelated")).isFalse();
    }
    @Test void billingEmailAcceptsSubdomainsAndRejectsAmbiguousAndAdversarialDomains() {
        assertThat(contact("owner+test@billing.example.invalid").email()).isEqualTo("owner+test@billing.example.invalid");
        for(String email : new String[]{"owner@example", "owner@@example.invalid", "owner@.example.invalid",
                "owner@example..invalid", "owner@"+"x".repeat(240), "owner@example.invalid\n"}) {
            assertThatThrownBy(()->contact(email)).isInstanceOf(IllegalArgumentException.class);
        }
    }
    @Test void contactValidationIsBoundedAndRejectsInvalidDomainAndPhoneCharacters() {
        String maximumEmail="x".repeat(241)+"@example.test";
        assertThat(contact(maximumEmail).email()).hasSize(254);
        for(String email:new String[]{"x"+maximumEmail,"@example.invalid","owner@","owner@example.invalid.",
                "owner\u2003@example.invalid","owner@"+"a.".repeat(120)})
            assertThatThrownBy(()->contact(email)).isInstanceOf(IllegalArgumentException.class);
        for(String phone:new String[]{"12","+94x12345","+94;12345","+94"+"1".repeat(30)})
            assertThatThrownBy(()->new Contact("Test","Owner","owner@example.invalid",phone,
                "Synthetic address","Colombo","Sri Lanka")).isInstanceOf(IllegalArgumentException.class);
        assertThat(new Contact("Test","Owner","owner@example.invalid","+94"+"1".repeat(29),
            "Synthetic address","Colombo","Sri Lanka").phone()).hasSize(32);
    }
    private Contact contact(String email) {
        return new Contact("Test","Owner",email,"+94112345678","Synthetic address","Colombo","Sri Lanka");
    }
}
