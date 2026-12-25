package com.minitienda.orders.order;

import java.util.List;

import jakarta.validation.Valid;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateOrderRequest(
    @NotBlank @Email String customerEmail,
    @NotEmpty @Size(max = 20) List<@Valid Item> items
) {
    public record Item(
        @NotBlank String sku,
        @NotNull @Min(1) @Max(100) Integer quantity
    ) {}
}
