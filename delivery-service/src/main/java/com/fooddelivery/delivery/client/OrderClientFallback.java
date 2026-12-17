package com.fooddelivery.delivery.client;

import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

/** Used when an OrderClient call fails or its circuit is open. A driver is not assigned blindly, so: 503. */
@Component
public class OrderClientFallback implements FallbackFactory<OrderClient> {

    @Override
    public OrderClient create(Throwable cause) {
        return orderId -> {
            throw FallbackErrors.toException("order-service", cause);
        };
    }
}
