package com.fooddelivery.order.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Customer, restaurant and delivery live in other databases. The order keeps their ids (no FKs) plus copies of the
 * few values it must show or check by itself.
 */
@Entity
@Table(name = "orders")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long customerId;

    @Column(length = 130)
    private String customerName;

    @Column(nullable = false)
    private Long restaurantId;

    @Column(length = 120)
    private String restaurantName;

    // Copied so "may this owner see / update this order?" needs no call to restaurant-service.
    @Column(nullable = false)
    private Long restaurantOwnerId;

    @Builder.Default
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OrderStatus status;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal totalAmount;

    @Column(nullable = false)
    private String deliveryAddress;

    @Column(length = 500)
    private String specialInstructions;

    // Snapshot of the delivery, updated by delivery-service.
    private Long deliveryId;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private DeliveryStatus deliveryStatus;

    private Long driverId;

    @Column(length = 130)
    private String driverName;

    @CreationTimestamp
    @Column(updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;

    public void addItem(OrderItem item) {
        item.setOrder(this);
        items.add(item);
    }

    public void applyDelivery(Long deliveryId, DeliveryStatus deliveryStatus, Long driverId, String driverName) {
        this.deliveryId = deliveryId;
        this.deliveryStatus = deliveryStatus;
        this.driverId = driverId;
        this.driverName = driverName;
    }
}
