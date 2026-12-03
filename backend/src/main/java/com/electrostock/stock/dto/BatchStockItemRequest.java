package com.electrostock.stock.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record BatchStockItemRequest(
    @NotBlank(message = "Component ID is required for every batch line")
    String componentId,

    @NotNull(message = "Quantity is required for every batch line")
    @Min(value = 1, message = "Quantity must be at least 1")
    @Max(value = 1000000, message = "Quantity must be 1,000,000 or less")
    Integer quantity
) {
}
