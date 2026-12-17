package com.fooddelivery.order.dto;

import com.fooddelivery.order.model.DeliveryStatus;
import com.fooddelivery.order.model.Order;
import com.fooddelivery.order.model.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderResponse(
        Long id,
        OrderStatus status,
        Long customerId,
        String customerName,
        Long restaurantId,
        String restaurantName,
        List<OrderItemResponse> items,
        BigDecimal totalAmount,
        String deliveryAddress,
        String specialInstructions,
        Long deliveryId,
        DeliveryStatus deliveryStatus,
        String driverName,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static OrderResponse from(Order o) {
        return new OrderResponse(
                o.getId(),
                o.getStatus(),
                o.getCustomerId(),
                o.getCustomerName(),
                o.getRestaurantId(),
                o.getRestaurantName(),
                o.getItems().stream().map(OrderItemResponse::from).toList(),
                o.getTotalAmount(),
                o.getDeliveryAddress(),
                o.getSpecialInstructions(),
                o.getDeliveryId(),
                o.getDeliveryStatus(),
                o.getDriverName(),
                o.getCreatedAt(),
                o.getUpdatedAt());
    }
}
