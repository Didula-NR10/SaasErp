package com.saaserp.erp.platform.billing.infrastructure.payhere;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.billing.payhere.retrieval")
public final class PayHereMerchantProperties {
    private final boolean enabled;
    private final String merchantId,appId,appSecret;
    public PayHereMerchantProperties(boolean enabled,String merchantId,String appId,String appSecret) {
        this.enabled=enabled;this.merchantId=merchantId;this.appId=appId;this.appSecret=appSecret;
        if(enabled && (merchantId==null || !merchantId.matches("[0-9]{1,32}")
                || !valid(appId) || !valid(appSecret)))
            throw new IllegalStateException("Invalid PayHere Merchant API configuration");
    }
    private static boolean valid(String value) {
        return value!=null && value.length()>=8 && value.length()<=1024
            && value.matches("[A-Za-z0-9._~-]+") && !value.isBlank();
    }
    public boolean enabled() { return enabled; }
    public String merchantId() { return merchantId; }
    String appId() { return appId; }
    String appSecret() { return appSecret; }
    @Override public String toString() { return "PayHereMerchantProperties[REDACTED]"; }
}
