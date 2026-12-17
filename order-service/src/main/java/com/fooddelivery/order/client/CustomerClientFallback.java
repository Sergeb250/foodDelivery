package com.fooddelivery.order.client;

import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

/** Used when a CustomerClient call fails or its circuit is open. An order needs the customer, so: 503. */
@Component
public class CustomerClientFallback implements FallbackFactory<CustomerClient> {

    @Override
    public CustomerClient create(Throwable cause) {
        return id -> {
            throw FallbackErrors.toException("customer-service", cause);
        };
    }
}
