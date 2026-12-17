package com.fooddelivery.order.model;

/** Copy of delivery-service's statuses, kept on the order as a snapshot of its delivery. */
public enum DeliveryStatus {
    PENDING,
    ASSIGNED,
    PICKED_UP,
    DELIVERED,
    CANCELLED
}
