package com.saaserp.erp.platform.billing.infrastructure.payhere;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Server-owned configuration. No generated diagnostic contains credential values. */
@ConfigurationProperties("app.billing.payhere")
public final class PayHereProperties {
    public enum Mode {
        SANDBOX("https://sandbox.payhere.lk/pay/checkout"),
        LIVE("https://www.payhere.lk/pay/checkout");

        private final URI checkoutEndpoint;
        Mode(String endpoint) { this.checkoutEndpoint = URI.create(endpoint); }
        public URI checkoutEndpoint() { return checkoutEndpoint; }
    }

    private final boolean enabled;
    private final Mode mode;
    private final String merchantId;
    private final String merchantSecret;
    private final URI notifyUrl;
    private final URI returnUrl;
    private final URI cancelUrl;

    public PayHereProperties(boolean enabled, Mode mode, String merchantId, String merchantSecret,
            String checkoutEndpoint, String notifyUrl, String returnUrl, String cancelUrl) {
        this.enabled = enabled;
        this.mode = mode == null ? Mode.SANDBOX : mode;
        this.merchantId = merchantId;
        this.merchantSecret = merchantSecret;
        // Overrides can assert an exact trusted endpoint, never change its destination.
        if (checkoutEndpoint != null && !checkoutEndpoint.isEmpty()
                && !this.mode.checkoutEndpoint().toString().equals(checkoutEndpoint)) {
            throw invalid();
        }
        this.notifyUrl = configuredUrl(notifyUrl);
        this.returnUrl = configuredUrl(returnUrl);
        this.cancelUrl = configuredUrl(cancelUrl);
        if (enabled && (merchantId == null || !merchantId.matches("[0-9]{1,32}")
                || merchantSecret == null || merchantSecret.isBlank()
                || merchantSecret.length() > 1024 || !merchantSecret.equals(merchantSecret.strip())
                || merchantSecret.chars().anyMatch(Character::isISOControl))) {
            throw invalid();
        }
    }

    public boolean enabled() { return enabled; }
    public Mode mode() { return mode; }
    public URI checkoutEndpoint() { return mode.checkoutEndpoint(); }
    public URI notifyUrl() { return notifyUrl; }
    public URI returnUrl() { return returnUrl; }
    public URI cancelUrl() { return cancelUrl; }
    String merchantId() { return merchantId; }
    String merchantSecret() { return merchantSecret; }

    private static URI configuredUrl(String value) {
        if (value == null || value.isEmpty()) return null;
        try {
            URI uri = URI.create(value);
            if (value.length() > 2048 || !"https".equals(uri.getScheme())
                    || uri.getHost() == null || uri.getRawUserInfo() != null
                    || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || (uri.getPort() != -1 && uri.getPort() != 443)
                    || !uri.normalize().equals(uri)) throw invalid();
            return uri;
        } catch (IllegalArgumentException invalidUrl) {
            // Never attach URI parsing errors, which can echo raw configuration.
            throw invalid();
        }
    }

    private static IllegalStateException invalid() {
        return new IllegalStateException("Invalid PayHere foundation configuration");
    }

    @Override public String toString() {
        return "PayHereProperties[enabled=" + enabled + ", mode=" + mode + ", credentials=REDACTED]";
    }
}
