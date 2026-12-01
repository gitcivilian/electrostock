package com.electrostock.stock.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record StockReceiptRequest(
    @NotBlank(message = "Component ID is required")
    String componentId,

    @NotNull(message = "Receipt quantity is required")
    @Min(value = 1, message = "Receipt quantity must be at least 1")
    @Max(value = 1000000, message = "Receipt quantity must be 1,000,000 or less")
    Integer quantity,

    @Size(max = 40, message = "Reference type must be 40 characters or fewer")
    String referenceType,

    @Size(max = 80, message = "Reference number must be 80 characters or fewer")
    String referenceNumber,

    @Size(max = 120, message = "Idempotency key must be 120 characters or fewer")
    String idempotencyKey,

    @Size(max = 300, message = "Reason/notes must be 300 characters or fewer")
    String reason
) {
}
