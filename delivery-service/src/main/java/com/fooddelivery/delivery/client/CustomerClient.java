package com.fooddelivery.delivery.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

/** customer-service: drivers are customer accounts with role DRIVER. */
@FeignClient(name = "customer-service", fallbackFactory = CustomerClientFallback.class)
public interface CustomerClient {

    @GetMapping("/internal/customers/drivers")
    List<DriverDto> getDrivers();

    @GetMapping("/internal/customers/drivers/{id}")
    DriverDto getDriver(@PathVariable("id") Long id);

    record DriverDto(Long id, String fullName, String phone) {
    }
}
