package com.fooddelivery.delivery.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/** Used when a CustomerClient call fails or its circuit is open. */
@Slf4j
@Component
public class CustomerClientFallback implements FallbackFactory<CustomerClient> {

    @Override
    public CustomerClient create(Throwable cause) {
        return new CustomerClient() {
            /**
             * No driver list: the delivery is still created, as PENDING, and an admin assigns a driver later.
             * Better than failing the whole order.placed message.
             */
            @Override
            public List<DriverDto> getDrivers() {
                log.warn("customer-service unavailable, delivery stays PENDING: {}", cause.toString());
                return List.of();
            }

            @Override
            public DriverDto getDriver(Long id) {
                throw FallbackErrors.toException("customer-service", cause);
            }
        };
    }
}
