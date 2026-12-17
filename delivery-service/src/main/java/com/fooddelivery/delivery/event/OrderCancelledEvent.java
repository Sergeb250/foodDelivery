package com.fooddelivery.delivery.event;

/** Received from order-service when an order is cancelled. */
public record OrderCancelledEvent(Long orderId) {
}
