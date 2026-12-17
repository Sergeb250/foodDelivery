package com.fooddelivery.delivery.dto;

import com.fooddelivery.delivery.model.DeliveryStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateDeliveryStatusRequest(@NotNull DeliveryStatus status) {
}
