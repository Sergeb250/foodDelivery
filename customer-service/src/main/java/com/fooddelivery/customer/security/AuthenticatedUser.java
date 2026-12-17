package com.fooddelivery.customer.security;

import com.fooddelivery.customer.model.Role;

/** The authenticated principal, rebuilt from the JWT claims on every request. */
public record AuthenticatedUser(Long id, String username, String fullName, Role role) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
