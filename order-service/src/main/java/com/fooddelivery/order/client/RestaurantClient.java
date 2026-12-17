package com.fooddelivery.order.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.math.BigDecimal;
import java.util.List;

/** restaurant-service: restaurant details and menu prices used to validate an order. */
@FeignClient(name = "restaurant-service", fallbackFactory = RestaurantClientFallback.class)
public interface RestaurantClient {

    @GetMapping("/api/restaurants/{id}")
    RestaurantDto getRestaurant(@PathVariable("id") Long id);

    @GetMapping("/api/restaurants/{id}/menu")
    List<MenuItemDto> getMenu(@PathVariable("id") Long restaurantId);

    record RestaurantDto(Long id, String name, String address, String city, boolean active, Long ownerId) {
    }

    record MenuItemDto(Long id, Long restaurantId, String name, BigDecimal price, boolean available) {
    }
}
