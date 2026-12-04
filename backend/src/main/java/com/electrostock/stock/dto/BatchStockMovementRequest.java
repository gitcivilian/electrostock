package com.electrostock.stock.dto;

import com.electrostock.stock.model.StockMovementType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record BatchStockMovementRequest(
    @NotNull(message = "Movement type is required")
    StockMovementType movementType,

    @Size(max = 80, message = "Reference number must be 80 characters or fewer")
    String referenceNumber,

    @Size(max = 300, message = "Reason/notes must be 300 characters or fewer")
    String reason,

    @NotEmpty(message = "At least one component line item is required")
    @Size(max = 50, message = "At most 50 line items are allowed per atomic batch")
    @Valid
    List<BatchStockItemRequest> items
) {
}
