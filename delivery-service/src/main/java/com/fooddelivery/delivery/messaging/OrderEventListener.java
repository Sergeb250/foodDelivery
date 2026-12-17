package com.fooddelivery.delivery.messaging;

import com.fooddelivery.delivery.config.RabbitConfig;
import com.fooddelivery.delivery.event.OrderCancelledEvent;
import com.fooddelivery.delivery.event.OrderPlacedEvent;
import com.fooddelivery.delivery.service.DeliveryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** Order events from order-service. An exception here makes RabbitMQ retry, then dead-letter the message. */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderEventListener {

    private final DeliveryService deliveryService;

    @RabbitListener(queues = RabbitConfig.ORDER_PLACED_QUEUE)
    public void onOrderPlaced(OrderPlacedEvent event) {
        log.info("Received order.placed for order #{}", event.orderId());
        deliveryService.createForOrder(event);
    }

    @RabbitListener(queues = RabbitConfig.ORDER_CANCELLED_QUEUE)
    public void onOrderCancelled(OrderCancelledEvent event) {
        log.info("Received order.cancelled for order #{}", event.orderId());
        deliveryService.cancelForOrder(event.orderId());
    }
}
