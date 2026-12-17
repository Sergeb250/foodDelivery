package com.fooddelivery.delivery.event;

import com.fooddelivery.delivery.model.DeliveryStatus;

/** Published whenever a delivery is created, assigned, picked up or delivered; order-service follows it. */
public record DeliveryStatusUpdatedEvent(
        Long orderId,
        Long deliveryId,
        DeliveryStatus status,
        Long driverId,
        String driverName
) {
}
