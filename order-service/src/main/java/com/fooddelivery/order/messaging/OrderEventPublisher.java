package com.fooddelivery.order.messaging;

import com.fooddelivery.order.config.RabbitConfig;
import com.fooddelivery.order.event.OrderCancelledEvent;
import com.fooddelivery.order.event.OrderPlacedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends OrderService's events to RabbitMQ. @TransactionalEventListener runs only after the database commit,
 * so delivery-service never hears about an order that was rolled back.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    @TransactionalEventListener
    public void publish(OrderPlacedEvent event) {
        send(RabbitConfig.ORDER_PLACED_KEY, event, event.orderId());
    }

    @TransactionalEventListener
    public void publish(OrderCancelledEvent event) {
        send(RabbitConfig.ORDER_CANCELLED_KEY, event, event.orderId());
    }

    private void send(String routingKey, Object event, Long orderId) {
        try {
            rabbitTemplate.convertAndSend(RabbitConfig.EVENTS_EXCHANGE, routingKey, event);
            log.info("Published {} for order #{}", routingKey, orderId);
        } catch (AmqpException ex) {
            // The order is already committed: the customer keeps it, and the failure is logged for follow-up.
            log.error("Could not publish {} for order #{}: {}", routingKey, orderId, ex.getMessage());
        }
    }
}
