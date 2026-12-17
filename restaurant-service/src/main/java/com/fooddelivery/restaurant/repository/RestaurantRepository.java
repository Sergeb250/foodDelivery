package com.fooddelivery.restaurant.repository;

import com.fooddelivery.restaurant.model.Restaurant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RestaurantRepository extends JpaRepository<Restaurant, Long> {

    List<Restaurant> findByActiveTrue();

    List<Restaurant> findByActiveTrueAndCityIgnoreCase(String city);

    List<Restaurant> findByActiveTrueAndCuisineTypeIgnoreCase(String cuisineType);

    List<Restaurant> findByActiveTrueAndCityIgnoreCaseAndCuisineTypeIgnoreCase(String city, String cuisineType);
}
