package com.electrostock.reporting.service;

import com.electrostock.catalog.dto.CategoryResponse;
import com.electrostock.catalog.dto.ComponentResponse;
import com.electrostock.catalog.service.CategoryService;
import com.electrostock.catalog.service.ComponentService;
import com.electrostock.reporting.dto.CategoryStockSummary;
import com.electrostock.reporting.dto.InventoryDashboardResponse;
import com.electrostock.reporting.dto.LowStockItemResponse;
import com.electrostock.stock.dto.StockMovementResponse;
import com.electrostock.stock.model.StockMovementType;
import com.electrostock.stock.service.StockService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
public class InventoryReportingService {

    private static final int RECENT_MOVEMENTS_LIMIT = 8;

    private static final List<String> INVENTORY_CSV_HEADERS = List.of(
        "Part Number",
        "Name",
        "Category Code",
        "Category Name",
        "Manufacturer",
        "Package",
        "Unit",
        "Storage Location",
        "Current Stock",
        "Reorder Threshold",
        "Low Stock",
        "Status",
        "Specifications",
        "Description",
        "Updated At"
    );

    private static final List<String> MOVEMENT_CSV_HEADERS = List.of(
        "Movement ID",
        "Occurred At",
        "Type",
        "Part Number",
        "Component Name",
        "Unit",
        "Quantity Delta",
        "Quantity",
        "Balance Before",
        "Balance After",
        "Reference Type",
        "Reference Number",
        "Idempotency Key",
        "Performed By",
        "Role",
        "Reason"
    );

    private final CategoryService categoryService;
    private final ComponentService componentService;
    private final StockService stockService;

    public InventoryReportingService(
        CategoryService categoryService,
        ComponentService componentService,
        StockService stockService
    ) {
        this.categoryService = categoryService;
        this.componentService = componentService;
        this.stockService = stockService;
    }

    public InventoryDashboardResponse getDashboard() {
        List<CategoryResponse> categories = categoryService.list(null, "ALL");
        List<ComponentResponse> components = componentService.list(null, null, "ALL", false);
        List<StockMovementResponse> movements = stockService.listMovements(null, null, null, null, null, null);

        int activeCategories = (int) categories.stream().filter(CategoryResponse::active).count();
        int activeComponents = (int) components.stream().filter(ComponentResponse::active).count();
        int inactiveComponents = components.size() - activeComponents;

        long totalUnitsOnHand = components.stream()
            .filter(ComponentResponse::active)
            .mapToLong(ComponentResponse::currentStock)
            .sum();

        List<LowStockItemResponse> lowStockItems = components.stream()
            .filter(ComponentResponse::lowStock)
            .map(component -> new LowStockItemResponse(
                component.id(),
                component.partNumber(),
                component.name(),
                component.categoryCode(),
                component.categoryName(),
                component.storageLocation(),
                component.unit() != null ? component.unit() : "pcs",
                component.currentStock(),
                component.reorderThreshold(),
                Math.max(0, component.reorderThreshold() - component.currentStock()),
                component.currentStock() == 0
            ))
            .sorted(Comparator
                .comparing(LowStockItemResponse::outOfStock).reversed()
                .thenComparing(Comparator.comparingInt(LowStockItemResponse::shortfall).reversed())
                .thenComparing(LowStockItemResponse::partNumber))
            .toList();

        int outOfStockCount = (int) lowStockItems.stream().filter(LowStockItemResponse::outOfStock).count();

        Map<String, List<ComponentResponse>> componentsByCategory = components.stream()
            .collect(Collectors.groupingBy(ComponentResponse::categoryId));

        List<CategoryStockSummary> categoryBreakdown = categories.stream()
            .map(category -> {
                List<ComponentResponse> items = componentsByCategory.getOrDefault(category.id(), List.of());
                int activeCount = (int) items.stream().filter(ComponentResponse::active).count();
                long units = items.stream().filter(ComponentResponse::active).mapToLong(ComponentResponse::currentStock).sum();
                int lowCount = (int) items.stream().filter(ComponentResponse::lowStock).count();
                return new CategoryStockSummary(
                    category.id(),
                    category.code(),
                    category.name(),
                    category.active(),
                    items.size(),
                    activeCount,
                    units,
                    lowCount
                );
            })
            .toList();

        Map<String, Long> movementCountsByType = new LinkedHashMap<>();
        for (StockMovementType type : StockMovementType.values()) {
            movementCountsByType.put(type.name(), 0L);
        }
        for (StockMovementResponse movement : movements) {
            movementCountsByType.merge(movement.movementType().name(), 1L, Long::sum);
        }

        List<StockMovementResponse> recentMovements = movements.stream()
            .limit(RECENT_MOVEMENTS_LIMIT)
            .toList();

        return new InventoryDashboardResponse(
            categories.size(),
            activeCategories,
            components.size(),
            activeComponents,
            inactiveComponents,
            totalUnitsOnHand,
            lowStockItems.size(),
            outOfStockCount,
            movements.size(),
            movementCountsByType,
            lowStockItems,
            categoryBreakdown,
            recentMovements
        );
    }

    public String exportInventoryCsv(
        String search,
        String categoryId,
        String status,
        boolean lowStockOnly
    ) {
        List<ComponentResponse> components = componentService.list(search, categoryId, status, lowStockOnly);
        List<List<Object>> rows = new ArrayList<>(components.size());
        for (ComponentResponse c : components) {
            String specs = c.specifications() == null || c.specifications().isEmpty()
                ? ""
                : c.specifications().entrySet().stream()
                    .map(entry -> entry.getKey() + ": " + entry.getValue())
                    .collect(Collectors.joining(" | "));
            rows.add(List.of(
                nullToEmpty(c.partNumber()),
                nullToEmpty(c.name()),
                nullToEmpty(c.categoryCode()),
                nullToEmpty(c.categoryName()),
                nullToEmpty(c.manufacturer()),
                nullToEmpty(c.packageType()),
                nullToEmpty(c.unit()),
                nullToEmpty(c.storageLocation()),
                c.currentStock(),
                c.reorderThreshold(),
                c.lowStock() ? "YES" : "NO",
                c.active() ? "ACTIVE" : "INACTIVE",
                specs,
                nullToEmpty(c.description()),
                c.updatedAt() != null ? c.updatedAt().toString() : ""
            ));
        }
        return CsvExportHelper.toCsv(INVENTORY_CSV_HEADERS, rows);
    }

    public String exportMovementsCsv(
        String componentId,
        String movementType,
        String performedBy,
        String search,
        Instant from,
        Instant to
    ) {
        List<StockMovementResponse> movements = stockService.listMovements(
            componentId,
            movementType,
            performedBy,
            search,
            from,
            to
        );
        List<List<Object>> rows = new ArrayList<>(movements.size());
        for (StockMovementResponse m : movements) {
            rows.add(List.of(
                nullToEmpty(m.id()),
                m.occurredAt() != null ? m.occurredAt().toString() : "",
                m.movementType().name(),
                nullToEmpty(m.partNumber()),
                nullToEmpty(m.componentName()),
                nullToEmpty(m.unit()),
                m.quantityDelta(),
                m.quantity(),
                m.balanceBefore(),
                m.balanceAfter(),
                nullToEmpty(m.referenceType()),
                nullToEmpty(m.referenceNumber()),
                nullToEmpty(m.idempotencyKey()),
                nullToEmpty(m.performedBy()),
                nullToEmpty(m.performedByRole()),
                nullToEmpty(m.reason())
            ));
        }
        return CsvExportHelper.toCsv(MOVEMENT_CSV_HEADERS, rows);
    }

    private static String nullToEmpty(String value) {
        return value != null ? value : "";
    }
}
