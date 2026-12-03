package com.electrostock.stock.dto;

import java.time.Instant;

public record StockReconciliationResponse(
    String componentId,
    String partNumber,
    String componentName,
    String unit,
    int currentStock,
    int ledgerCalculatedStock,
    long movementCount,
    boolean balanced,
    Instant lastMovementAt
) {
}
