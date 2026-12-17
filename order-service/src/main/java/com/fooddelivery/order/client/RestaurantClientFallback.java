package com.fooddelivery.order.client;

import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/** Used when a RestaurantClient call fails or its circuit is open. Prices must be current, so: 503, no cached menu. */
@Component
public class RestaurantClientFallback implements FallbackFactory<RestaurantClient> {

    @Override
    public RestaurantClient create(Throwable cause) {
        return new RestaurantClient() {
            @Override
            public RestaurantDto getRestaurant(Long id) {
                throw FallbackErrors.toException("restaurant-service", cause);
            }

            @Override
            public List<MenuItemDto> getMenu(Long restaurantId) {
                throw FallbackErrors.toException("restaurant-service", cause);
            }
        };
    }
}
