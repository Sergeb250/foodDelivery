package com.fooddelivery.order.service;

import com.fooddelivery.order.client.CustomerClient;
import com.fooddelivery.order.client.CustomerClient.CustomerDto;
import com.fooddelivery.order.client.RestaurantClient;
import com.fooddelivery.order.client.RestaurantClient.MenuItemDto;
import com.fooddelivery.order.client.RestaurantClient.RestaurantDto;
import com.fooddelivery.order.dto.OrderItemRequest;
import com.fooddelivery.order.dto.OrderResponse;
import com.fooddelivery.order.dto.PlaceOrderRequest;
import com.fooddelivery.order.event.DeliveryStatusUpdatedEvent;
import com.fooddelivery.order.event.OrderCancelledEvent;
import com.fooddelivery.order.event.OrderPlacedEvent;
import com.fooddelivery.order.exception.BadRequestException;
import com.fooddelivery.order.exception.ResourceNotFoundException;
import com.fooddelivery.order.model.DeliveryStatus;
import com.fooddelivery.order.model.Order;
import com.fooddelivery.order.model.OrderItem;
import com.fooddelivery.order.model.OrderStatus;
import com.fooddelivery.order.repository.OrderRepository;
import com.fooddelivery.order.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrderService {

    private static final Set<OrderStatus> RESTAURANT_STATUSES =
            EnumSet.of(OrderStatus.CONFIRMED, OrderStatus.PREPARING, OrderStatus.READY_FOR_PICKUP);
    private static final Set<OrderStatus> CANCELLABLE_STATUSES =
            EnumSet.of(OrderStatus.PLACED, OrderStatus.CONFIRMED);

    private final OrderRepository orderRepository;
    private final CustomerClient customerClient;
    private final RestaurantClient restaurantClient;
    private final NotificationService notificationService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public OrderResponse placeOrder(PlaceOrderRequest request, AuthenticatedUser currentUser) {
        long start = System.currentTimeMillis();

        CustomerDto customer = customerClient.getCustomer(currentUser.id());
        RestaurantDto restaurant = restaurantClient.getRestaurant(request.restaurantId());
        if (!restaurant.active()) {
            throw new BadRequestException("Restaurant is currently not accepting orders");
        }

        String deliveryAddress = StringUtils.hasText(request.deliveryAddress())
                ? request.deliveryAddress()
                : customer.deliveryAddress();
        if (!StringUtils.hasText(deliveryAddress)) {
            throw new BadRequestException(
                    "No delivery address: provide one in the request or save one on your profile");
        }

        // One call for the whole menu instead of one per item. Prices always come from restaurant-service,
        // never from the client.
        Map<Long, MenuItemDto> menu = restaurantClient.getMenu(restaurant.id()).stream()
                .collect(Collectors.toMap(MenuItemDto::id, Function.identity()));

        Order order = Order.builder()
                .customerId(customer.id())
                .customerName(customer.fullName())
                .restaurantId(restaurant.id())
                .restaurantName(restaurant.name())
                .restaurantOwnerId(restaurant.ownerId())
                .status(OrderStatus.PLACED)
                // delivery-service creates the delivery when it receives OrderPlacedEvent.
                .deliveryStatus(DeliveryStatus.PENDING)
                .deliveryAddress(deliveryAddress)
                .specialInstructions(request.specialInstructions())
                .totalAmount(BigDecimal.ZERO)
                .build();

        BigDecimal total = BigDecimal.ZERO;
        for (OrderItemRequest itemRequest : request.items()) {
            MenuItemDto menuItem = menu.get(itemRequest.menuItemId());
            if (menuItem == null) {
                throw new BadRequestException(
                        "Menu item " + itemRequest.menuItemId() + " does not belong to restaurant " + restaurant.id());
            }
            if (!menuItem.available()) {
                throw new BadRequestException("Menu item '" + menuItem.name() + "' is currently unavailable");
            }
            BigDecimal subtotal = menuItem.price().multiply(BigDecimal.valueOf(itemRequest.quantity()));
            order.addItem(OrderItem.builder()
                    .menuItemId(menuItem.id())
                    .menuItemName(menuItem.name())
                    .quantity(itemRequest.quantity())
                    .unitPrice(menuItem.price())
                    .subtotal(subtotal)
                    .build());
            total = total.add(subtotal);
        }
        order.setTotalAmount(total);

        Order saved = orderRepository.save(order);

        // Sent to RabbitMQ after the commit (OrderEventPublisher); the request does not wait for delivery-service.
        eventPublisher.publishEvent(new OrderPlacedEvent(
                saved.getId(), customer.id(), customer.fullName(), customer.phone(), restaurant.ownerId(),
                restaurant.name(), total, restaurant.address() + ", " + restaurant.city(), deliveryAddress));

        notificationService.sendOrderConfirmation(saved);
        notificationService.notifyRestaurantOfNewOrder(saved);

        log.info("Order #{} placed in {} ms", saved.getId(), System.currentTimeMillis() - start);
        return OrderResponse.from(saved);
    }

    public OrderResponse getById(Long id, AuthenticatedUser currentUser) {
        Order order = findOrder(id);
        requireParticipant(order, currentUser);
        return OrderResponse.from(order);
    }

    public List<OrderResponse> getMyOrders(AuthenticatedUser currentUser) {
        return orderRepository.findByCustomerIdOrderByCreatedAtDesc(currentUser.id()).stream()
                .map(OrderResponse::from)
                .toList();
    }

    public List<OrderResponse> getOrdersForRestaurant(Long restaurantId, AuthenticatedUser currentUser) {
        RestaurantDto restaurant = restaurantClient.getRestaurant(restaurantId);
        if (!currentUser.isAdmin() && !restaurant.ownerId().equals(currentUser.id())) {
            throw new AccessDeniedException("Only the restaurant owner can view its orders");
        }
        return orderRepository.findByRestaurantIdOrderByCreatedAtDesc(restaurantId).stream()
                .map(OrderResponse::from)
                .toList();
    }

    /** Every order placed at any restaurant owned by the current user. */
    public List<OrderResponse> getIncomingOrders(AuthenticatedUser currentUser) {
        return orderRepository.findByRestaurantOwnerIdOrderByCreatedAtDesc(currentUser.id()).stream()
                .map(OrderResponse::from)
                .toList();
    }

    /** Restaurant-side progress: PLACED -> CONFIRMED -> PREPARING -> READY_FOR_PICKUP. */
    @Transactional
    public OrderResponse updateStatus(Long id, OrderStatus newStatus, AuthenticatedUser currentUser) {
        Order order = findOrder(id);
        if (!currentUser.isAdmin() && !order.getRestaurantOwnerId().equals(currentUser.id())) {
            throw new AccessDeniedException("Only the restaurant owner can update this order");
        }
        if (!RESTAURANT_STATUSES.contains(newStatus)) {
            throw new BadRequestException("Status " + newStatus + " cannot be set here. Allowed: " + RESTAURANT_STATUSES
                    + ". Use the cancel endpoint to cancel; delivery statuses are driven by the delivery.");
        }
        OrderStatus current = order.getStatus();
        if (current.ordinal() >= OrderStatus.OUT_FOR_DELIVERY.ordinal() || newStatus.ordinal() <= current.ordinal()) {
            throw new BadRequestException("Invalid order status transition: " + current + " -> " + newStatus);
        }
        order.setStatus(newStatus);
        notificationService.sendOrderStatusUpdate(order);
        return OrderResponse.from(order);
    }

    @Transactional
    public OrderResponse cancel(Long id, AuthenticatedUser currentUser) {
        Order order = findOrder(id);
        if (!currentUser.isAdmin() && !order.getCustomerId().equals(currentUser.id())) {
            throw new AccessDeniedException("Only the customer who placed the order can cancel it");
        }
        if (!CANCELLABLE_STATUSES.contains(order.getStatus())) {
            throw new BadRequestException("Order can no longer be cancelled (status: " + order.getStatus() + ")");
        }
        order.setStatus(OrderStatus.CANCELLED);
        order.setDeliveryStatus(DeliveryStatus.CANCELLED);
        eventPublisher.publishEvent(new OrderCancelledEvent(order.getId()));
        notificationService.sendOrderCancelled(order);
        return OrderResponse.from(order);
    }

    /** From DeliveryStatusUpdatedEvent: keeps the delivery snapshot current and moves the order along with it. */
    @Transactional
    public void applyDeliveryUpdate(DeliveryStatusUpdatedEvent event) {
        Order order = findOrder(event.orderId());
        if (order.getStatus() == OrderStatus.CANCELLED) {
            log.info("Order #{} is cancelled, delivery {} ignored", order.getId(), event.status());
            return;
        }
        order.applyDelivery(event.deliveryId(), event.status(), event.driverId(), event.driverName());
        OrderStatus newStatus = switch (event.status()) {
            case PICKED_UP -> OrderStatus.OUT_FOR_DELIVERY;
            case DELIVERED -> OrderStatus.DELIVERED;
            default -> order.getStatus();
        };
        if (newStatus != order.getStatus()) {
            order.setStatus(newStatus);
            notificationService.sendOrderStatusUpdate(order);
        }
    }

    private Order findOrder(Long id) {
        return orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id " + id));
    }

    private void requireParticipant(Order order, AuthenticatedUser currentUser) {
        boolean isCustomer = order.getCustomerId().equals(currentUser.id());
        boolean isRestaurantOwner = order.getRestaurantOwnerId().equals(currentUser.id());
        boolean isDriver = currentUser.id().equals(order.getDriverId());
        if (!currentUser.isAdmin() && !isCustomer && !isRestaurantOwner && !isDriver) {
            throw new AccessDeniedException("Not allowed to view this order");
        }
    }
}
