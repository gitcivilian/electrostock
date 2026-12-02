package com.electrostock.stock.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record StockIssueRequest(
    @NotBlank(message = "Component ID is required")
    String componentId,

    @NotNull(message = "Issue quantity is required")
    @Min(value = 1, message = "Issue quantity must be at least 1")
    @Max(value = 1000000, message = "Issue quantity must be 1,000,000 or less")
    Integer quantity,

    @Size(max = 80, message = "Reference number must be 80 characters or fewer")
    String referenceNumber,

    @Size(max = 300, message = "Reason/notes must be 300 characters or fewer")
    String reason
) {
}
