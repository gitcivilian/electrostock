package com.electrostock.reporting.dto;

import com.electrostock.stock.dto.StockMovementResponse;
import java.util.List;
import java.util.Map;

public record InventoryDashboardResponse(
    int totalCategories,
    int activeCategories,
    int totalComponents,
    int activeComponents,
    int inactiveComponents,
    long totalUnitsOnHand,
    int lowStockCount,
    int outOfStockCount,
    int totalMovements,
    Map<String, Long> movementCountsByType,
    List<LowStockItemResponse> lowStockItems,
    List<CategoryStockSummary> categoryBreakdown,
    List<StockMovementResponse> recentMovements
) {
}
