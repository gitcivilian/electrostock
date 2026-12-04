package com.electrostock.reporting.dto;

public record LowStockItemResponse(
    String id,
    String partNumber,
    String name,
    String categoryCode,
    String categoryName,
    String storageLocation,
    String unit,
    int currentStock,
    int reorderThreshold,
    int shortfall,
    boolean outOfStock
) {
}
