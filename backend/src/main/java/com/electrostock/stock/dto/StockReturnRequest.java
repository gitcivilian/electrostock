package com.electrostock.stock.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record StockReturnRequest(
    @NotBlank(message = "Component ID is required")
    String componentId,

    @NotNull(message = "Return quantity is required")
    @Min(value = 1, message = "Return quantity must be at least 1")
    @Max(value = 1000000, message = "Return quantity must be 1,000,000 or less")
    Integer quantity,

    @Size(max = 80, message = "Reference number must be 80 characters or fewer")
    String referenceNumber,

    @NotBlank(message = "Return reason is required")
    @Size(max = 300, message = "Return reason must be 300 characters or fewer")
    String reason
) {
}
