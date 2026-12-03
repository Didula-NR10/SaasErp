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
    private Contact contact(String email) {
        return new Contact("Test","Owner",email,"+94112345678","Synthetic address","Colombo","Sri Lanka");
    }
}
