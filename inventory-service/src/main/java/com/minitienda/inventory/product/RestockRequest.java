package com.minitienda.inventory.product;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;

public record RestockRequest(
    @Positive @Max(10000) int quantity
) {}
