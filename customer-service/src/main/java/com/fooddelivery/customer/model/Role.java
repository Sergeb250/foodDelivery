package com.fooddelivery.customer.model;

// The role names are also read by the other services from the JWT "role" claim.
public enum Role {
    CUSTOMER,
    RESTAURANT_OWNER,
    DRIVER,
    ADMIN
}
