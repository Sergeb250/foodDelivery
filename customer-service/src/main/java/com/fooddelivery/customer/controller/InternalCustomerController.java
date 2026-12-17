package com.fooddelivery.customer.controller;

import com.fooddelivery.customer.dto.DriverResponse;
import com.fooddelivery.customer.service.CustomerService;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Service-to-service endpoints. Any authenticated caller may use them (the user's token is forwarded), and the
 * gateway will not route /internal/** from outside.
 */
@Tag(name = "Internal (service-to-service)")
@RestController
@RequestMapping("/internal/customers")
@RequiredArgsConstructor
public class InternalCustomerController {

    private final CustomerService customerService;

    @GetMapping("/drivers")
    public List<DriverResponse> drivers() {
        return customerService.getDrivers();
    }

    @GetMapping("/drivers/{id}")
    public DriverResponse driver(@PathVariable Long id) {
        return customerService.getDriver(id);
    }
}
