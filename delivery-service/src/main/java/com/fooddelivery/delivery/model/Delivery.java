package com.fooddelivery.delivery.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Order, customer and driver live in other databases. The delivery keeps their ids (no FKs) and copies of what a
 * driver needs on the road (names, phone, addresses), taken when the delivery is created or assigned.
 */
@Entity
@Table(name = "deliveries")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Delivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Unique: one delivery per order, so a repeated create request returns the existing delivery.
    @Column(nullable = false, unique = true)
    private Long orderId;

    @Column(nullable = false)
    private Long customerId;

    @Column(length = 130)
    private String customerName;

    @Column(length = 30)
    private String customerPhone;

    @Column(nullable = false)
    private Long restaurantOwnerId;

    @Column(length = 120)
    private String restaurantName;

    @Column(precision = 10, scale = 2)
    private BigDecimal orderTotal;

    private Long driverId;

    @Column(length = 130)
    private String driverName;

    @Column(length = 30)
    private String driverPhone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DeliveryStatus status;

    @Column(nullable = false)
    private String pickupAddress;

    @Column(nullable = false)
    private String deliveryAddress;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;

    private LocalDateTime assignedAt;

    private LocalDateTime pickedUpAt;

    private LocalDateTime deliveredAt;
}
