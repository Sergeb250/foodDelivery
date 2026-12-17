package com.fooddelivery.order.event;

/** Published after an order is cancelled, so delivery-service can cancel its delivery. */
public record OrderCancelledEvent(Long orderId) {
}
