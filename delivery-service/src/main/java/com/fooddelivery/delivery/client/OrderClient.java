package com.fooddelivery.delivery.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/** order-service: the current order status, checked before an admin assigns a driver. */
@FeignClient(name = "order-service", fallbackFactory = OrderClientFallback.class)
public interface OrderClient {

    @GetMapping("/api/orders/{id}")
    OrderDto getOrder(@PathVariable("id") Long orderId);

    /** Only the fields delivery-service reads; the status is text so the order enum is not copied here. */
    record OrderDto(Long id, String status) {
    }
}
