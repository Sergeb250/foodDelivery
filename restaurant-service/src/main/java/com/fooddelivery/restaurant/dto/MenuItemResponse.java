package com.fooddelivery.restaurant.dto;

import com.fooddelivery.restaurant.model.MenuItem;

import java.math.BigDecimal;

public record MenuItemResponse(
        Long id,
        Long restaurantId,
        String name,
        String description,
        BigDecimal price,
        String category,
        boolean available
) {

    public static MenuItemResponse from(MenuItem m) {
        return new MenuItemResponse(m.getId(), m.getRestaurant().getId(), m.getName(), m.getDescription(),
                m.getPrice(), m.getCategory(), m.isAvailable());
    }
}
