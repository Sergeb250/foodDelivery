package com.fooddelivery.order.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ objects this service needs. Spring declares them on the broker at startup; declaring the same
 * exchange from several services is fine as long as the settings match.
 */
@Configuration
public class RabbitConfig {

    public static final String EVENTS_EXCHANGE = "food-delivery.events";
    public static final String DEAD_LETTER_EXCHANGE = "food-delivery.dlx";

    public static final String ORDER_PLACED_KEY = "order.placed";
    public static final String ORDER_CANCELLED_KEY = "order.cancelled";
    public static final String DELIVERY_STATUS_KEY = "delivery.status-updated";

    public static final String DELIVERY_STATUS_QUEUE = "order.delivery-status-updated";
    public static final String DELIVERY_STATUS_DLQ = DELIVERY_STATUS_QUEUE + ".dlq";

    @Bean
    public TopicExchange eventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE);
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE);
    }

    /** Messages that fail every retry are moved to the dead letter queue instead of being lost. */
    @Bean
    public Queue deliveryStatusQueue() {
        return QueueBuilder.durable(DELIVERY_STATUS_QUEUE)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(DELIVERY_STATUS_DLQ)
                .build();
    }

    @Bean
    public Queue deliveryStatusDeadLetterQueue() {
        return QueueBuilder.durable(DELIVERY_STATUS_DLQ).build();
    }

    @Bean
    public Binding deliveryStatusBinding() {
        return BindingBuilder.bind(deliveryStatusQueue()).to(eventsExchange()).with(DELIVERY_STATUS_KEY);
    }

    @Bean
    public Binding deliveryStatusDeadLetterBinding() {
        return BindingBuilder.bind(deliveryStatusDeadLetterQueue()).to(deadLetterExchange()).with(DELIVERY_STATUS_DLQ);
    }

    /** Events travel as JSON; Spring Boot uses this converter for both sending and receiving. */
    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }
}
