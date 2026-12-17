package com.fooddelivery.order.service;

import com.fooddelivery.order.model.Order;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Stand-in for an email / SMS / push provider, as in the monolith. Messages are only logged.
 * Every public method runs on a background thread (@Async), so the provider delay no longer slows the caller.
 */
@Slf4j
@Async
@Service
public class NotificationService {

    private final long simulatedDelayMs;

    public NotificationService(@Value("${app.notification.simulated-delay-ms:0}") long simulatedDelayMs) {
        this.simulatedDelayMs = simulatedDelayMs;
    }

    public void sendOrderConfirmation(Order order) {
        send("customer #" + order.getCustomerId(), "Order #%d confirmed. Total: %s. We'll keep you posted!"
                .formatted(order.getId(), order.getTotalAmount()));
    }

    public void notifyRestaurantOfNewOrder(Order order) {
        send("owner #" + order.getRestaurantOwnerId(), "New order #%d for %s (%d item lines)"
                .formatted(order.getId(), order.getRestaurantName(), order.getItems().size()));
    }

    public void sendOrderStatusUpdate(Order order) {
        send("customer #" + order.getCustomerId(), "Order #%d is now %s".formatted(order.getId(), order.getStatus()));
    }

    public void sendOrderCancelled(Order order) {
        send("customer #" + order.getCustomerId(), "Order #%d has been cancelled".formatted(order.getId()));
        send("owner #" + order.getRestaurantOwnerId(), "Order #%d was cancelled".formatted(order.getId()));
    }

    private void send(String recipient, String message) {
        if (simulatedDelayMs > 0) {
            try {
                Thread.sleep(simulatedDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        log.info("[NOTIFICATION] to={} :: {}", recipient, message);
    }
}
