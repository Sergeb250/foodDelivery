package com.fooddelivery.delivery.config;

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

/** RabbitMQ objects this service needs: its two queues (each with a dead letter queue) and the exchanges. */
@Configuration
public class RabbitConfig {

    public static final String EVENTS_EXCHANGE = "food-delivery.events";
    public static final String DEAD_LETTER_EXCHANGE = "food-delivery.dlx";

    public static final String ORDER_PLACED_KEY = "order.placed";
    public static final String ORDER_CANCELLED_KEY = "order.cancelled";
    public static final String DELIVERY_STATUS_KEY = "delivery.status-updated";

    public static final String ORDER_PLACED_QUEUE = "delivery.order-placed";
    public static final String ORDER_CANCELLED_QUEUE = "delivery.order-cancelled";

    @Bean
    public TopicExchange eventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE);
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE);
    }

    @Bean
    public Queue orderPlacedQueue() {
        return queueWithDeadLetter(ORDER_PLACED_QUEUE);
    }

    @Bean
    public Queue orderPlacedDeadLetterQueue() {
        return QueueBuilder.durable(ORDER_PLACED_QUEUE + ".dlq").build();
    }

    @Bean
    public Binding orderPlacedBinding() {
        return BindingBuilder.bind(orderPlacedQueue()).to(eventsExchange()).with(ORDER_PLACED_KEY);
    }

    @Bean
    public Binding orderPlacedDeadLetterBinding() {
        return BindingBuilder.bind(orderPlacedDeadLetterQueue()).to(deadLetterExchange()).with(ORDER_PLACED_QUEUE + ".dlq");
    }

    @Bean
    public Queue orderCancelledQueue() {
        return queueWithDeadLetter(ORDER_CANCELLED_QUEUE);
    }

    @Bean
    public Queue orderCancelledDeadLetterQueue() {
        return QueueBuilder.durable(ORDER_CANCELLED_QUEUE + ".dlq").build();
    }

    @Bean
    public Binding orderCancelledBinding() {
        return BindingBuilder.bind(orderCancelledQueue()).to(eventsExchange()).with(ORDER_CANCELLED_KEY);
    }

    @Bean
    public Binding orderCancelledDeadLetterBinding() {
        return BindingBuilder.bind(orderCancelledDeadLetterQueue()).to(deadLetterExchange())
                .with(ORDER_CANCELLED_QUEUE + ".dlq");
    }

    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }

    /** Messages that fail every retry go to "<name>.dlq" through the dead letter exchange instead of being lost. */
    private static Queue queueWithDeadLetter(String name) {
        return QueueBuilder.durable(name)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(name + ".dlq")
                .build();
    }
}
