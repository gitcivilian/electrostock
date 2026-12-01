package com.electrostock.stock.dto;

import com.electrostock.stock.model.StockMovementType;
import java.time.Instant;

public record StockMovementResponse(
    String id,
    String componentId,
    String partNumber,
    String componentName,
    String unit,
    StockMovementType movementType,
    int quantityDelta,
    int quantity,
    int balanceBefore,
    int balanceAfter,
    String referenceType,
    String referenceNumber,
    String idempotencyKey,
    String reason,
    String performedBy,
    String performedByRole,
    Instant occurredAt
) {
}
