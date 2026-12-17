package com.fooddelivery.order.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** customer-service, called over HTTP. Feign writes the implementation of this interface at startup. */
@FeignClient(name = "customer-service", fallbackFactory = CustomerClientFallback.class)
public interface CustomerClient {

    @GetMapping("/api/customers/{id}")
    CustomerDto getCustomer(@PathVariable("id") Long id);

    record CustomerDto(Long id, String firstName, String lastName, String phone, String deliveryAddress) {

        public String fullName() {
            return firstName + " " + lastName;
        }
    }
}
