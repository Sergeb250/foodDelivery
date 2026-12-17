package com.fooddelivery.order.repository;

import com.fooddelivery.order.model.Order;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrderRepository extends JpaRepository<Order, Long> {

    List<Order> findByCustomerIdOrderByCreatedAtDesc(Long customerId);

    List<Order> findByRestaurantIdOrderByCreatedAtDesc(Long restaurantId);

    // The monolith joined orders → restaurants → customers; the copied owner id makes it a plain column filter.
    List<Order> findByRestaurantOwnerIdOrderByCreatedAtDesc(Long ownerId);
}
