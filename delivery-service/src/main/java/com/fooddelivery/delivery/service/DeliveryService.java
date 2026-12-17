package com.fooddelivery.delivery.service;

import com.fooddelivery.delivery.client.CustomerClient;
import com.fooddelivery.delivery.client.CustomerClient.DriverDto;
import com.fooddelivery.delivery.client.OrderClient;
import com.fooddelivery.delivery.client.OrderClient.OrderDto;
import com.fooddelivery.delivery.dto.DeliveryResponse;
import com.fooddelivery.delivery.event.DeliveryStatusUpdatedEvent;
import com.fooddelivery.delivery.event.OrderPlacedEvent;
import com.fooddelivery.delivery.exception.BadRequestException;
import com.fooddelivery.delivery.exception.ResourceNotFoundException;
import com.fooddelivery.delivery.model.Delivery;
import com.fooddelivery.delivery.model.DeliveryStatus;
import com.fooddelivery.delivery.model.Role;
import com.fooddelivery.delivery.repository.DeliveryRepository;
import com.fooddelivery.delivery.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeliveryService {

    private static final List<DeliveryStatus> ACTIVE_STATUSES =
            List.of(DeliveryStatus.ASSIGNED, DeliveryStatus.PICKED_UP);
    private static final Set<String> CLOSED_ORDER_STATUSES = Set.of("CANCELLED", "DELIVERED");

    private final DeliveryRepository deliveryRepository;
    private final CustomerClient customerClient;
    private final OrderClient orderClient;
    private final NotificationService notificationService;
    private final ApplicationEventPublisher eventPublisher;

    /** From OrderPlacedEvent: creates the delivery for a new order and assigns the first free driver, if any. */
    @Transactional
    public void createForOrder(OrderPlacedEvent request) {
        // Idempotent: RabbitMQ may deliver the same event twice (for example after a retry).
        if (deliveryRepository.findByOrderId(request.orderId()).isPresent()) {
            log.info("Delivery for order #{} already exists, event ignored", request.orderId());
            return;
        }
        Delivery delivery = Delivery.builder()
                .orderId(request.orderId())
                .customerId(request.customerId())
                .customerName(request.customerName())
                .customerPhone(request.customerPhone())
                .restaurantOwnerId(request.restaurantOwnerId())
                .restaurantName(request.restaurantName())
                .orderTotal(request.orderTotal())
                .status(DeliveryStatus.PENDING)
                .pickupAddress(request.pickupAddress())
                .deliveryAddress(request.deliveryAddress())
                .build();

        findAvailableDriver().ifPresent(driver -> assign(delivery, driver));

        Delivery saved = deliveryRepository.save(delivery);
        publishStatus(saved);
        if (saved.getDriverId() != null) {
            notificationService.notifyDriverAssigned(saved);
        }
    }

    /** From OrderCancelledEvent. order-service only allows cancelling before pickup, so this is a safety check. */
    @Transactional
    public void cancelForOrder(Long orderId) {
        deliveryRepository.findByOrderId(orderId).ifPresent(delivery -> {
            if (delivery.getStatus() == DeliveryStatus.PICKED_UP || delivery.getStatus() == DeliveryStatus.DELIVERED) {
                log.warn("Order #{} was cancelled but its delivery is already {}", orderId, delivery.getStatus());
                return;
            }
            delivery.setStatus(DeliveryStatus.CANCELLED);
        });
    }

    public DeliveryResponse getById(Long id, AuthenticatedUser currentUser) {
        Delivery delivery = findDelivery(id);
        requireParticipant(delivery, currentUser);
        return DeliveryResponse.from(delivery);
    }

    public DeliveryResponse getByOrderId(Long orderId, AuthenticatedUser currentUser) {
        Delivery delivery = deliveryRepository.findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("No delivery found for order " + orderId));
        requireParticipant(delivery, currentUser);
        return DeliveryResponse.from(delivery);
    }

    /** Drivers see the deliveries assigned to them; everyone else sees deliveries of their own orders. */
    public List<DeliveryResponse> getMine(AuthenticatedUser currentUser) {
        List<Delivery> deliveries = currentUser.role() == Role.DRIVER
                ? deliveryRepository.findByDriverIdOrderByCreatedAtDesc(currentUser.id())
                : deliveryRepository.findByCustomerIdOrderByCreatedAtDesc(currentUser.id());
        return deliveries.stream().map(DeliveryResponse::from).toList();
    }

    public List<DeliveryResponse> getAll(DeliveryStatus status) {
        List<Delivery> deliveries = status != null
                ? deliveryRepository.findByStatusOrderByCreatedAtDesc(status)
                : deliveryRepository.findAll();
        return deliveries.stream().map(DeliveryResponse::from).toList();
    }

    @Transactional
    public DeliveryResponse assignDriver(Long deliveryId, Long driverId) {
        Delivery delivery = findDelivery(deliveryId);
        if (delivery.getStatus() != DeliveryStatus.PENDING && delivery.getStatus() != DeliveryStatus.ASSIGNED) {
            throw new BadRequestException("Cannot (re)assign a driver once delivery is " + delivery.getStatus());
        }
        // The order may have changed since the delivery was created: ask order-service for its current state.
        OrderDto order = orderClient.getOrder(delivery.getOrderId());
        if (CLOSED_ORDER_STATUSES.contains(order.status())) {
            throw new BadRequestException("Order " + order.id() + " is " + order.status() + ": no driver needed");
        }
        DriverDto driver = customerClient.getDriver(driverId);
        assign(delivery, driver);
        publishStatus(delivery);
        notificationService.notifyDriverAssigned(delivery);
        return DeliveryResponse.from(delivery);
    }

    @Transactional
    public DeliveryResponse updateStatus(Long deliveryId, DeliveryStatus newStatus, AuthenticatedUser currentUser) {
        Delivery delivery = findDelivery(deliveryId);
        boolean isAssignedDriver = currentUser.id().equals(delivery.getDriverId());
        if (!currentUser.isAdmin() && !isAssignedDriver) {
            throw new AccessDeniedException("Only the assigned driver can update this delivery");
        }

        DeliveryStatus current = delivery.getStatus();
        if (current == DeliveryStatus.ASSIGNED && newStatus == DeliveryStatus.PICKED_UP) {
            delivery.setStatus(DeliveryStatus.PICKED_UP);
            delivery.setPickedUpAt(LocalDateTime.now());
        } else if (current == DeliveryStatus.PICKED_UP && newStatus == DeliveryStatus.DELIVERED) {
            delivery.setStatus(DeliveryStatus.DELIVERED);
            delivery.setDeliveredAt(LocalDateTime.now());
        } else {
            throw new BadRequestException("Invalid delivery status transition: " + current + " -> " + newStatus);
        }
        // order-service moves the order to OUT_FOR_DELIVERY / DELIVERED when it receives the event.
        publishStatus(delivery);

        notificationService.sendDeliveryStatusUpdate(delivery);
        return DeliveryResponse.from(delivery);
    }

    private void assign(Delivery delivery, DriverDto driver) {
        delivery.setDriverId(driver.id());
        delivery.setDriverName(driver.fullName());
        delivery.setDriverPhone(driver.phone());
        delivery.setStatus(DeliveryStatus.ASSIGNED);
        delivery.setAssignedAt(LocalDateTime.now());
    }

    /** First driver account that has no delivery in progress. */
    private Optional<DriverDto> findAvailableDriver() {
        return customerClient.getDrivers().stream()
                .filter(driver -> deliveryRepository.countByDriverIdAndStatusIn(driver.id(), ACTIVE_STATUSES) == 0)
                .findFirst();
    }

    /** Sent to RabbitMQ after the commit by DeliveryEventPublisher. */
    private void publishStatus(Delivery delivery) {
        eventPublisher.publishEvent(new DeliveryStatusUpdatedEvent(delivery.getOrderId(), delivery.getId(),
                delivery.getStatus(), delivery.getDriverId(), delivery.getDriverName()));
    }

    private Delivery findDelivery(Long id) {
        return deliveryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery not found with id " + id));
    }

    private void requireParticipant(Delivery delivery, AuthenticatedUser currentUser) {
        boolean isCustomer = delivery.getCustomerId().equals(currentUser.id());
        boolean isDriver = currentUser.id().equals(delivery.getDriverId());
        boolean isRestaurantOwner = delivery.getRestaurantOwnerId().equals(currentUser.id());
        if (!currentUser.isAdmin() && !isCustomer && !isDriver && !isRestaurantOwner) {
            throw new AccessDeniedException("Not allowed to view this delivery");
        }
    }
}
