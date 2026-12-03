package com.saaserp.erp.platform.billing.application;

import com.saaserp.erp.platform.billing.domain.BillingPaymentAttempt;
import java.math.BigDecimal;
import java.net.URI;
import java.util.Map;

/** Hosted form/notification capability; separate from simulator initiation/retrieval. */
public interface HostedPaymentProvider {
    String NOTIFY_PATH = "/api/v1/billing/provider-notifications/payhere";
    int MAX_CALLBACK_BYTES = 16_384;
    String providerCode();
    String environment();
    String merchantId();
    URI notificationUri();
    Form checkout(BillingPaymentAttempt attempt, Contact contact);
    Notification verifyNotification(byte[] body);

    record Contact(String firstName, String lastName, String email, String phone,
            String address, String city, String country) {
        public Contact {
            check(firstName, 100); check(lastName, 100); check(email, 254);
            check(phone, 32); check(address, 250); check(city, 100); check(country, 100);
            if (!validEmail(email) || !validPhone(phone)) throw new IllegalArgumentException("Invalid billing contact");
        }
        private static boolean validEmail(String value) {
            int at = value.indexOf('@');
            if (at <= 0 || at != value.lastIndexOf('@') || at == value.length()-1) return false;
            boolean dot = false, segment = false;
            for (int i=0; i<value.length(); i++) {
                char c=value.charAt(i);
                if (Character.isWhitespace(c)) return false;
                if (i<=at) continue;
                if (c=='.') {
                    if (!segment) return false;
                    dot=true; segment=false;
                } else segment=true;
            }
            return dot && segment;
        }
        private static boolean validPhone(String value) {
            if (value.length()<3) return false;
            for (int i=0; i<value.length(); i++) {
                char c=value.charAt(i);
                if (!(c>='0'&&c<='9') && "+ ()-".indexOf(c)<0) return false;
            }
            return true;
        }
        private static void check(String value, int maximum) {
            if (value == null || value.isBlank() || value.length() > maximum
                    || !value.equals(value.strip()) || value.contains("<") || value.contains(">")
                    || value.chars().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException("Invalid billing contact");
        }
        @Override public String toString() { return "BillingContact[REDACTED]"; }
    }
    record Form(String action, Map<String,String> fields) {
        public Form { fields = Map.copyOf(fields); }
        @Override public String toString() { return "HostedForm[REDACTED]"; }
    }
    /** No plaintext unsigned payment ID, custom tenant value or invented provider event ID. */
    record Notification(String merchantId, String orderReference, BigDecimal amount,
            String currency, String providerStatus, String signedDigest,
            String paymentReferenceDigest, String payloadDigest) {
        @Override public String toString() { return "HostedNotification[REDACTED]"; }
    }
}
