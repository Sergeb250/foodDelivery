package com.fooddelivery.delivery.service;

import com.fooddelivery.delivery.model.Delivery;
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

    public void notifyDriverAssigned(Delivery delivery) {
        send("driver #" + delivery.getDriverId(), "New delivery #%d: pick up at %s, drop off at %s"
                .formatted(delivery.getId(), delivery.getPickupAddress(), delivery.getDeliveryAddress()));
    }

    public void sendDeliveryStatusUpdate(Delivery delivery) {
        send("customer #" + delivery.getCustomerId(), "Delivery for order #%d is now %s"
                .formatted(delivery.getOrderId(), delivery.getStatus()));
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
