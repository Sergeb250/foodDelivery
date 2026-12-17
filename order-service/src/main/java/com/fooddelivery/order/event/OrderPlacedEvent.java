package com.fooddelivery.order.event;

import java.math.BigDecimal;

/**
 * Published after a new order is saved. Carries everything delivery-service needs to create the delivery,
 * so it does not have to call back to order-service or customer-service for it.
 */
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
