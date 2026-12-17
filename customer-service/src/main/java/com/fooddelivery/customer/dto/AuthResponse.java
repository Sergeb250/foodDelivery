package com.fooddelivery.customer.dto;

public record AuthResponse(
        String token,
        String tokenType,
        long expiresInMs,
        CustomerResponse customer
) {
}
