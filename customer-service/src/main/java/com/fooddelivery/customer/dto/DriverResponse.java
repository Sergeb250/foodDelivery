package com.fooddelivery.customer.dto;

import com.fooddelivery.customer.model.Customer;

/** What delivery-service needs to know about a driver: no email, no address. */
public record DriverResponse(Long id, String fullName, String phone) {

    public static DriverResponse from(Customer c) {
        return new DriverResponse(c.getId(), c.getFullName(), c.getPhone());
    }
}
