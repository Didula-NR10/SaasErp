package com.saaserp.erp.platform.billing.infrastructure.payhere;

import com.saaserp.erp.platform.billing.application.PaymentGateway.CheckoutRequest;
import com.saaserp.erp.platform.billing.domain.BillingMoney;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/** PayHere MD5 compatibility only; not an original-body signature or payment authority. */
public final class PayHereChecksum {
    private static final BigDecimal MAX_AMOUNT = BigDecimal.valueOf(BillingMoney.SCHEMA_MAX_MINOR_UNITS, 2);
    private final String merchantId;
    private final String hashedSecret;

    public PayHereChecksum(PayHereProperties properties) {
        if (properties == null || !properties.enabled()) {
            throw new IllegalStateException("PayHere foundation is disabled");
        }
        this.merchantId = properties.merchantId();
        this.hashedSecret = hex(md5(properties.merchantSecret()));
    }

    /** Future application adapter supplies immutable server-owned terms, never browser pricing. */
    public CheckoutFields checkout(CheckoutRequest request) {
        if (request == null) throw invalid();
        validateOrder(request.providerOrderReference());
        BigDecimal amount = validateAmount(request.amount(), request.currency());
        String formatted = amount.toPlainString();
        return new CheckoutFields(formatted, BillingMoney.SUPPORTED_CURRENCY,
            hex(md5(merchantId + request.providerOrderReference() + formatted
                + BillingMoney.SUPPORTED_CURRENCY + hashedSecret)));
    }

    /** Input is decoded form fields, retaining multiplicity and exact signed text. */
    public SignedFields verifyCallback(Map<String, List<String>> form) {
        if (form == null) throw invalid();
        String merchant = required(form, "merchant_id");
        String order = required(form, "order_id");
        String rawAmount = required(form, "payhere_amount");
        String currency = required(form, "payhere_currency");
        String code = required(form, "status_code");
        String signature = required(form, "md5sig");
        if (!merchantId.equals(merchant) || !rawAmount.matches("[0-9]{1,20}(?:\\.[0-9]{1,2})?")
                || !signature.matches("[0-9A-F]{32}")) throw invalid();
        validateOrder(order);
        BigDecimal amount = validateAmount(new BigDecimal(rawAmount), currency);
        PayHereStatus status = PayHereStatus.fromCode(code);
        byte[] expected = md5(merchant + order + rawAmount + currency + code + hashedSecret);
        if (!MessageDigest.isEqual(expected, HexFormat.of().parseHex(signature))) throw invalid();
        // payment_id/custom fields deliberately cannot enter this signed-fields result.
        return new SignedFields(merchant, order, rawAmount, amount, currency, status);
    }

    private static String required(Map<String, List<String>> fields, String name) {
        List<String> values = fields.get(name);
        if (values == null || values.size() != 1 || values.getFirst() == null
                || values.getFirst().isEmpty() || values.getFirst().length() > 128) throw invalid();
        return values.getFirst();
    }

    private static void validateOrder(String order) {
        if (order == null || !order.matches("[A-Za-z0-9._:-]{1,128}")) throw invalid();
    }

    private static BigDecimal validateAmount(BigDecimal amount, String currency) {
        if (!BillingMoney.SUPPORTED_CURRENCY.equals(currency) || amount == null || amount.signum() <= 0
                || amount.scale() > 2 || amount.compareTo(MAX_AMOUNT) > 0) throw invalid();
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private static byte[] md5(String value) {
        try {
            return MessageDigest.getInstance("MD5").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("PayHere compatibility algorithm unavailable");
        }
    }

    private static String hex(byte[] value) { return HexFormat.of().withUpperCase().formatHex(value); }
    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid PayHere checksum input");
    }
    @Override public String toString() { return "PayHereChecksum[credentials=REDACTED]"; }

    public record CheckoutFields(String amount, String currency, String hash) { }
    /** Only these fields are checksum-covered; this is not a verified financial event. */
    public record SignedFields(String merchantId, String orderId, String signedAmount,
            BigDecimal amount, String currency, PayHereStatus status) {
        @Override public String toString() { return "PayHereSignedFields[status=" + status + "]"; }
    }
}
