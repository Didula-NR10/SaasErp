package com.saaserp.erp.platform.billing.infrastructure.payhere;

import com.saaserp.erp.platform.billing.application.HostedPaymentProvider;
import com.saaserp.erp.platform.billing.application.PaymentGateway;
import com.saaserp.erp.platform.billing.domain.BillingPaymentAttempt;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

public final class PayHereHostedPaymentProvider implements HostedPaymentProvider {
    private static final Set<String> FIELDS=Set.of("merchant_id","order_id","payment_id","payhere_amount",
        "payhere_currency","status_code","md5sig","custom_1","custom_2","method","status_message",
        "card_holder_name","card_no","card_expiry");
    private final PayHereProperties properties;
    private final PayHereChecksum checksum;
    public PayHereHostedPaymentProvider(PayHereProperties properties, PayHereChecksum checksum) {
        if(!properties.enabled() || properties.mode()!=PayHereProperties.Mode.SANDBOX
                || properties.notifyUrl()==null || properties.returnUrl()==null || properties.cancelUrl()==null
                || !NOTIFY_PATH.equals(properties.notifyUrl().getRawPath()))
            throw new IllegalStateException("Invalid PayHere hosted checkout configuration");
        this.properties=properties; this.checksum=checksum;
    }
    @Override public String providerCode() { return "PAYHERE"; }
    @Override public String environment() { return "SANDBOX"; }
    @Override public String merchantId() { return properties.merchantId(); }
    @Override public URI notificationUri() { return properties.notifyUrl(); }
    @Override public Form checkout(BillingPaymentAttempt attempt, Contact contact) {
        if(!providerCode().equals(attempt.providerCode()) || !environment().equals(attempt.providerEnvironment()))
            throw invalid();
        var terms=checksum.checkout(new PaymentGateway.CheckoutRequest(
            attempt.providerOrderReference(),attempt.amount(),attempt.currency()));
        return new Form(properties.checkoutEndpoint().toString(),Map.ofEntries(
            Map.entry("merchant_id",merchantId()),Map.entry("order_id",attempt.providerOrderReference()),
            Map.entry("amount",terms.amount()),Map.entry("currency",terms.currency()),Map.entry("hash",terms.hash()),
            Map.entry("notify_url",notificationUri().toString()),Map.entry("return_url",properties.returnUrl().toString()),
            Map.entry("cancel_url",properties.cancelUrl().toString()),Map.entry("items","HICH order "+attempt.orderId()),
            Map.entry("first_name",contact.firstName()),Map.entry("last_name",contact.lastName()),
            Map.entry("email",contact.email()),Map.entry("phone",contact.phone()),Map.entry("address",contact.address()),
            Map.entry("city",contact.city()),Map.entry("country",contact.country())));
    }
    @Override public Notification verifyNotification(byte[] body) {
        Map<String,List<String>> fields=parse(body);
        var signed=checksum.verifyCallback(fields);
        String payment=single(fields,"payment_id");
        if(!payment.matches("[A-Za-z0-9._:-]{1,128}"))throw invalid();
        String status=single(fields,"status_code");
        String semantic=String.join("|",signed.merchantId(),signed.orderId(),signed.amount().toPlainString(),
            signed.currency(),status);
        return new Notification(signed.merchantId(),signed.orderId(),signed.amount(),signed.currency(),status,
            digest(semantic.getBytes(StandardCharsets.UTF_8)),digest(payment.getBytes(StandardCharsets.UTF_8)),digest(body));
    }
    static Map<String,List<String>> parse(byte[] body) {
        if(body==null || body.length==0 || body.length>MAX_CALLBACK_BYTES)throw invalid();
        for(byte value:body)if(value<32 || value>126)throw invalid();
        String[] pairs=new String(body,StandardCharsets.US_ASCII).split("&",-1);
        if(pairs.length>32)throw invalid();
        Map<String,List<String>> fields=new HashMap<>();
        for(String pair:pairs) {
            int equal=pair.indexOf('=');
            if(equal<=0)throw invalid();
            String key=decode(pair.substring(0,equal)),value=decode(pair.substring(equal+1));
            if(!FIELDS.contains(key) || value.length()>2048
                    || value.chars().anyMatch(Character::isISOControl)
                    || fields.putIfAbsent(key,List.of(value))!=null)throw invalid();
        }
        return fields;
    }
    private static String decode(String encoded) {
        var bytes=new ByteArrayOutputStream();
        for(int i=0;i<encoded.length();i++) {
            char c=encoded.charAt(i);
            if(c=='+')bytes.write(' ');
            else if(c=='%') {
                if(i+2>=encoded.length())throw invalid();
                int first=Character.digit(encoded.charAt(++i),16),second=Character.digit(encoded.charAt(++i),16);
                if(first<0 || second<0)throw invalid();
                bytes.write(first*16+second);
            } else bytes.write(c);
        }
        try { return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString(); }
        catch(CharacterCodingException malformed) { throw invalid(); }
    }
    private static String single(Map<String,List<String>> fields,String key) {
        var values=fields.get(key);
        if(values==null || values.size()!=1 || values.getFirst().isEmpty())throw invalid();
        return values.getFirst();
    }
    private static String digest(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch(NoSuchAlgorithmException impossible) { throw new IllegalStateException("Checksum unavailable"); }
    }
    private static IllegalArgumentException invalid() { return new IllegalArgumentException("Invalid PayHere notification"); }
    @Override public String toString() { return "PayHereHostedProvider[REDACTED]"; }
}
