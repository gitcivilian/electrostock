package com.electrostock.stock.dto;

import com.electrostock.stock.model.StockMovementType;
import com.electrostock.stock.model.StockRole;

/**
 * Shared command contract for stock movements, including verified goods receipts
 * invoked by Member 3's procurement module.
 */
public record StockMovementCommand(
    String componentId,
    StockMovementType movementType,
    int quantityDelta,
    String referenceType,
    String referenceNumber,
    String idempotencyKey,
    String reason,
    String performedBy,
    StockRole performedByRole
) {
}
