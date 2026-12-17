package com.fooddelivery.delivery.repository;

import com.fooddelivery.delivery.model.Delivery;
import com.fooddelivery.delivery.model.DeliveryStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    Optional<Delivery> findByOrderId(Long orderId);

    List<Delivery> findByDriverIdOrderByCreatedAtDesc(Long driverId);

    // The monolith joined deliveries → orders → customers; the copied customer id makes it a plain filter.
    List<Delivery> findByCustomerIdOrderByCreatedAtDesc(Long customerId);

    List<Delivery> findByStatusOrderByCreatedAtDesc(DeliveryStatus status);

    long countByDriverIdAndStatusIn(Long driverId, Collection<DeliveryStatus> statuses);
}
