package com.electrostock.reporting.dto;

public record CategoryStockSummary(
    String categoryId,
    String categoryCode,
    String categoryName,
    boolean active,
    int componentCount,
    int activeComponentCount,
    long totalUnitsOnHand,
    int lowStockCount
) {
}
