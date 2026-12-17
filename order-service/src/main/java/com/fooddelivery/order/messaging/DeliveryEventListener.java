package com.fooddelivery.order.messaging;

import com.fooddelivery.order.config.RabbitConfig;
import com.fooddelivery.order.event.DeliveryStatusUpdatedEvent;
import com.fooddelivery.order.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** Keeps each order in step with its delivery. An exception here makes RabbitMQ retry, then dead-letter. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeliveryEventListener {

    private final OrderService orderService;

    @RabbitListener(queues = RabbitConfig.DELIVERY_STATUS_QUEUE)
    public void onDeliveryStatusUpdated(DeliveryStatusUpdatedEvent event) {
        log.info("Received delivery {} for order #{}", event.status(), event.orderId());
        orderService.applyDeliveryUpdate(event);
    }
}
