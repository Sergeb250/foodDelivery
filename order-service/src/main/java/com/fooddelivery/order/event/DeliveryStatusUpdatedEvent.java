package com.fooddelivery.order.event;

import com.fooddelivery.order.model.DeliveryStatus;

/** Received from delivery-service whenever a delivery is created, assigned, picked up or delivered. */
public record DeliveryStatusUpdatedEvent(
        Long orderId,
        Long deliveryId,
        DeliveryStatus status,
        Long driverId,
        String driverName
) {
}
