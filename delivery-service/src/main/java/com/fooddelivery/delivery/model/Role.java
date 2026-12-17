package com.fooddelivery.delivery.model;

// Copy of customer-service's Role: services share no code, only the role names inside the JWT.
public enum Role {
    CUSTOMER,
    RESTAURANT_OWNER,
    DRIVER,
    ADMIN
}
