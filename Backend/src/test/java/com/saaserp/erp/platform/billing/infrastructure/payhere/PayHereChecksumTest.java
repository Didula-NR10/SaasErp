package com.saaserp.erp.platform.billing.infrastructure.payhere;

import com.saaserp.erp.platform.billing.application.PaymentGateway.CheckoutRequest;
import com.saaserp.erp.platform.billing.domain.PaymentAttemptState;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class PayHereChecksumTest {
    // Synthetic fixtures. Literal expected hashes independently calculated with Node crypto.
    private static final String SECRET = "stage04a-synthetic-secret";
    private static final String CHECKOUT = "E9760C693FBF8226DBDA0A8E9BCE9F3C";
    private static final String CALLBACK = "A64A9930BF986E1EE1E0F77FBAB67469";
    private final PayHereChecksum checksum = checksum(SECRET);

    private static PayHereChecksum checksum(String secret) {
        return new PayHereChecksum(new PayHereProperties(true, PayHereProperties.Mode.SANDBOX,
            "1000000", secret, null, null, null, null));
    }
    private static CheckoutRequest request(String amount, String currency) {
        return new CheckoutRequest("ORDER-123", new BigDecimal(amount), currency);
    }
    private static Map<String, List<String>> callback() {
        return new HashMap<>(Map.of("merchant_id", List.of("1000000"),
            "order_id", List.of("ORDER-123"), "payhere_amount", List.of("1000.00"),
            "payhere_currency", List.of("LKR"), "status_code", List.of("2"),
            "md5sig", List.of(CALLBACK)));
    }
    private void rejected(String field, String value) {
        var fields = callback();
        fields.put(field, List.of(value));
        assertThatThrownBy(() -> checksum.verifyCallback(fields)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void checkoutMatchesIndependentKnownAnswer() {
        assertThat(checksum.checkout(request("1000.00", "LKR")).hash()).isEqualTo(CHECKOUT);
    }
    @Test void checkoutIsDeterministicAndReturnsTheExactHashedAmount() {
        var first = checksum.checkout(request("1000.00", "LKR"));
        assertThat(checksum.checkout(request(first.amount(), first.currency()))).isEqualTo(first);
        assertThat(first.amount()).isEqualTo("1000.00");
    }
    @Test void checkoutFormatsExactTwoDecimalsWithoutGroupingOrRounding() {
        for (String amount : List.of("1000", "1000.0", "1E+3")) {
            assertThat(checksum.checkout(request(amount, "LKR")))
                .isEqualTo(new PayHereChecksum.CheckoutFields("1000.00", "LKR", CHECKOUT));
        }
        assertThat(checksum.checkout(request("0.01", "LKR")).amount()).isEqualTo("0.01");
        assertThat(checksum.checkout(request("9999999999.99", "LKR")).amount())
            .isEqualTo("9999999999.99");
    }
    @Test void checkoutFormattingIsIndependentOfDefaultLocale() {
        Locale previous = Locale.getDefault();
        try {
            for (Locale locale : List.of(Locale.GERMANY, Locale.forLanguageTag("tr-TR"))) {
                Locale.setDefault(locale);
                assertThat(checksum.checkout(request("1000.00", "LKR")).hash()).isEqualTo(CHECKOUT);
            }
        } finally { Locale.setDefault(previous); }
    }
    @Test void checksumUsesExplicitUtf8ForOpaqueMerchantSecret() {
        assertThat(checksum("stage04a-synthetic-é").checkout(request("1000.00", "LKR")).hash())
            .isEqualTo("5056CC2C780BAF58E682C0B819F2BB82");
    }
    @Test void checkoutRejectsInvalidAmountsIncludingPrecisionAndSchemaOverflow() {
        for (String amount : List.of("0", "-1.00", "0.001", "1.000", "10000000000.00", "1E+1000")) {
            assertThatThrownBy(() -> checksum.checkout(request(amount, "LKR")))
                .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> checksum.checkout(new CheckoutRequest("ORDER-123", null, "LKR")))
            .isInstanceOf(IllegalArgumentException.class);
    }
    @Test void checkoutRejectsUnsupportedCurrency() {
        for (String currency : List.of("USD", "lkr", "LKR ")) {
            assertThatThrownBy(() -> checksum.checkout(request("1000.00", currency)))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }
    @Test void checkoutRejectsMissingAndMalformedRequiredFields() {
        assertThatThrownBy(() -> checksum.checkout(null)).isInstanceOf(IllegalArgumentException.class);
        for (String order : Arrays.asList(null, "", " ", "order\n", "x".repeat(129))) {
            assertThatThrownBy(() -> checksum.checkout(new CheckoutRequest(order, BigDecimal.ONE, "LKR")))
                .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> checksum.checkout(new CheckoutRequest("ORDER-123", BigDecimal.ONE, null)))
            .isInstanceOf(IllegalArgumentException.class);
    }
    @Test void validIndependentCallbackSignatureReturnsOnlySignedFields() {
        var result = checksum.verifyCallback(callback());
        assertThat(result).isEqualTo(new PayHereChecksum.SignedFields("1000000", "ORDER-123",
            "1000.00", new BigDecimal("1000.00"), "LKR", PayHereStatus.SUCCESSFUL));
    }
    @Test void incorrectCallbackSignatureIsRejected() { rejected("md5sig", "0".repeat(32)); }
    @Test void modifiedSignedAmountIsRejected() { rejected("payhere_amount", "1000.01"); }
    @Test void modifiedSignedCurrencyIsRejected() { rejected("payhere_currency", "USD"); }
    @Test void modifiedSignedStatusIsRejected() { rejected("status_code", "0"); }
    @Test void modifiedSignedOrderIsRejected() { rejected("order_id", "ORDER-124"); }
    @Test void incorrectMerchantIdentityIsRejected() { rejected("merchant_id", "1000001"); }
    @Test void missingMalformedAndNonCanonicalSignatureIsRejected() {
        var fields = callback();
        fields.remove("md5sig");
        assertThatThrownBy(() -> checksum.verifyCallback(fields)).isInstanceOf(IllegalArgumentException.class);
        for (String signature : List.of("", "A".repeat(31), "G".repeat(32), CALLBACK.toLowerCase(Locale.ROOT),
                CALLBACK + " ")) rejected("md5sig", signature);
    }
    @Test void originalAmountRepresentationIsVerifiedWithoutNormalizingSignedText() {
        var vectors = Map.of("1000", "96C873B9DA4A46B3BA52044AC2EA2467",
            "1000.0", "240B107D919BBD44A211C96FB832E0DC",
            "01000.00", "C28AEF9B8994C70704BCE7FAD40BD7AD");
        vectors.forEach((amount, signature) -> {
            var fields = callback();
            fields.put("payhere_amount", List.of(amount));
            fields.put("md5sig", List.of(signature));
            var result = checksum.verifyCallback(fields);
            assertThat(result.signedAmount()).isEqualTo(amount);
            assertThat(result.amount()).isEqualTo(new BigDecimal("1000.00"));
        });
        rejected("payhere_amount", "1000"); // Original 1000.00 signature must not match.
    }
    @Test void allRequiredCallbackFieldsAreSingleValuedAndBounded() {
        for (String key : callback().keySet()) {
            for (List<String> values : Arrays.asList(null, List.<String>of(), List.of(""),
                    Arrays.asList((String)null), List.of(callback().get(key).getFirst(),
                        callback().get(key).getFirst()), List.of("x".repeat(129)))) {
                var fields = callback();
                fields.put(key, values);
                assertThatThrownBy(() -> checksum.verifyCallback(fields))
                    .isInstanceOf(IllegalArgumentException.class);
            }
        }
        assertThatThrownBy(() -> checksum.verifyCallback(null)).isInstanceOf(IllegalArgumentException.class);
    }
    @Test void callbackRejectsNonDecimalOrInvalidAmountRepresentations() {
        for (String amount : List.of("+1000.00", "1e3", "1,000.00", "1000.000", " 1000.00", "0.00",
                "-1.00", "10000000000.00", "NaN")) rejected("payhere_amount", amount);
    }
    @Test void documentedStatusesMapToCandidatesWithoutChangingTheStateMachine() {
        assertThat(PayHereStatus.fromCode("2").candidateAttemptState()).isEqualTo(PaymentAttemptState.SUCCEEDED);
        assertThat(PayHereStatus.fromCode("0").candidateAttemptState()).isEqualTo(PaymentAttemptState.PENDING);
        assertThat(PayHereStatus.fromCode("-1").candidateAttemptState()).isEqualTo(PaymentAttemptState.CANCELLED);
        assertThat(PayHereStatus.fromCode("-2").candidateAttemptState()).isEqualTo(PaymentAttemptState.FAILED);
        assertThat(PayHereStatus.fromCode("-3")).isEqualTo(PayHereStatus.CHARGEBACK);
    }
    @Test void chargebackCannotBeSilentlyMappedToAFinancialTransition() {
        assertThat(PayHereStatus.CHARGEBACK.requiresReconciliation()).isTrue();
        assertThatThrownBy(PayHereStatus.CHARGEBACK::candidateAttemptState)
            .isInstanceOf(UnsupportedOperationException.class);
        assertThat(PayHereStatus.PENDING.requiresReconciliation()).isFalse();
    }
    @Test void unknownAndAmbiguousStatusesNeverDefaultToSuccess() {
        for (String code : Arrays.asList(null, "", "1", "3", "02", "-0", " 2", "2.0", "-4")) {
            assertThatThrownBy(() -> PayHereStatus.fromCode(code)).isInstanceOf(IllegalArgumentException.class);
        }
        rejected("status_code", "1");
    }
    @Test void unsignedPaymentAndCustomFieldsCannotBecomeAuthenticatedFinancialIdentity() {
        var fields = callback();
        fields.put("payment_id", List.of("forged-payment"));
        fields.put("custom_1", List.of("other-tenant"));
        fields.put("custom_2", List.of("grant-subscription"));
        var first = checksum.verifyCallback(fields);
        fields.put("payment_id", List.of("different-payment"));
        fields.put("custom_1", List.of("another-tenant"));
        assertThat(checksum.verifyCallback(fields)).isEqualTo(first);
        assertThat(Arrays.stream(PayHereChecksum.SignedFields.class.getRecordComponents())
            .map(java.lang.reflect.RecordComponent::getName))
            .containsExactly("merchantId", "orderId", "signedAmount", "amount", "currency", "status");
    }
    @Test void diagnosticsDoNotRevealCredentialsOrFullSignedInputs() {
        assertThat(checksum.toString()).doesNotContain(SECRET, CALLBACK, "1000000");
        assertThat(checksum.verifyCallback(callback()).toString()).doesNotContain("ORDER-123", "1000.00", CALLBACK);
        var fields = callback();
        fields.put("md5sig", List.of(SECRET));
        assertThatThrownBy(() -> checksum.verifyCallback(fields)).hasMessage("Invalid PayHere checksum input");
    }
}
