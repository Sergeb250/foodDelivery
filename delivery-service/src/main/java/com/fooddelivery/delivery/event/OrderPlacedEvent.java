package com.fooddelivery.delivery.event;

import java.math.BigDecimal;

/** Received from order-service when an order is placed. Same JSON fields as order-service's record. */
public record OrderPlacedEvent(
        Long orderId,
        Long customerId,
        String customerName,
        String customerPhone,
        Long restaurantOwnerId,
        String restaurantName,
        BigDecimal orderTotal,
        String pickupAddress,
        String deliveryAddress
) {
}
