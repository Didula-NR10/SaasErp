package com.saaserp.erp.platform.notifications;

import java.util.UUID;

public final class UnavailableNotificationDeliveryPort implements NotificationDeliveryPort {
    @Override
    public DeliveryResult deliver(UUID deliveryId, String templateKey, String recipient, String renderedMessage) {
        return new DeliveryResult(false,false,null);
    }
}
