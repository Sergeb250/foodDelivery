package com.fooddelivery.delivery.dto;

import com.fooddelivery.delivery.model.Delivery;
import com.fooddelivery.delivery.model.DeliveryStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record DeliveryResponse(
        Long id,
        DeliveryStatus status,
        Long orderId,
        BigDecimal orderTotal,
        String restaurantName,
        String pickupAddress,
        Long customerId,
        String customerName,
        String customerPhone,
        String deliveryAddress,
        Long driverId,
        String driverName,
        String driverPhone,
        LocalDateTime createdAt,
        LocalDateTime assignedAt,
        LocalDateTime pickedUpAt,
        LocalDateTime deliveredAt
) {

    public static DeliveryResponse from(Delivery d) {
        return new DeliveryResponse(
                d.getId(),
                d.getStatus(),
                d.getOrderId(),
                d.getOrderTotal(),
                d.getRestaurantName(),
                d.getPickupAddress(),
                d.getCustomerId(),
                d.getCustomerName(),
                d.getCustomerPhone(),
                d.getDeliveryAddress(),
                d.getDriverId(),
                d.getDriverName(),
                d.getDriverPhone(),
                d.getCreatedAt(),
                d.getAssignedAt(),
                d.getPickedUpAt(),
                d.getDeliveredAt());
    }
}
