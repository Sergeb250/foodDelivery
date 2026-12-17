package com.fooddelivery.delivery.dto;

import jakarta.validation.constraints.NotNull;

public record AssignDriverRequest(@NotNull Long driverId) {
}
