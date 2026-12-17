package com.fooddelivery.delivery.messaging;

import com.fooddelivery.delivery.config.RabbitConfig;
import com.fooddelivery.delivery.event.DeliveryStatusUpdatedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Sends DeliveryService's events to RabbitMQ, only after the delivery change is committed. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeliveryEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    @TransactionalEventListener
    public void publish(DeliveryStatusUpdatedEvent event) {
        try {
            rabbitTemplate.convertAndSend(RabbitConfig.EVENTS_EXCHANGE, RabbitConfig.DELIVERY_STATUS_KEY, event);
            log.info("Published delivery {} for order #{}", event.status(), event.orderId());
        } catch (AmqpException ex) {
            // The delivery change is already committed; the failure is logged for follow-up.
            log.error("Could not publish delivery {} for order #{}: {}", event.status(), event.orderId(), ex.getMessage());
        }
    }
}
