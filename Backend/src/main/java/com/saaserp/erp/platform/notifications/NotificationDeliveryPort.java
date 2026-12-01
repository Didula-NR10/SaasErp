package com.saaserp.erp.platform.notifications;

import java.util.UUID;

public interface NotificationDeliveryPort {
    DeliveryResult deliver(UUID deliveryId, String templateKey, String recipient, String renderedMessage);
    record DeliveryResult(boolean accepted, boolean confirmed, String providerReference) {}
}
