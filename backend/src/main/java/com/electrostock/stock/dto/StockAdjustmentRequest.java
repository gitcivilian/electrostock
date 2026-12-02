package com.electrostock.stock.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record StockAdjustmentRequest(
    @NotBlank(message = "Component ID is required")
    String componentId,

    @NotNull(message = "Adjustment quantity delta is required")
    @Min(value = -1000000, message = "Adjustment delta must be -1,000,000 or greater")
    @Max(value = 1000000, message = "Adjustment delta must be 1,000,000 or less")
    Integer quantityDelta,

    @Size(max = 80, message = "Reference number must be 80 characters or fewer")
    String referenceNumber,

    @NotBlank(message = "Adjustment reason is required for audit compliance")
    @Size(max = 300, message = "Adjustment reason must be 300 characters or fewer")
    String reason
) {
}
