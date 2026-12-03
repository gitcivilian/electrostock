package com.electrostock.reporting;

import com.electrostock.catalog.dto.CategoryResponse;
import com.electrostock.catalog.dto.ComponentResponse;
import com.electrostock.catalog.service.CategoryService;
import com.electrostock.catalog.service.ComponentService;
import com.electrostock.reporting.dto.InventoryDashboardResponse;
import com.electrostock.reporting.service.InventoryReportingService;
import com.electrostock.stock.dto.StockMovementResponse;
import com.electrostock.stock.model.StockMovementType;
import com.electrostock.stock.service.StockService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryReportingServiceTest {

    @Mock
    private CategoryService categoryService;

    @Mock
    private ComponentService componentService;

    @Mock
    private StockService stockService;

    private InventoryReportingService reportingService;

    @BeforeEach
    void setUp() {
        reportingService = new InventoryReportingService(categoryService, componentService, stockService);
    }

    @Test
    void getDashboardComputesSummaryLowStockAndCategoryBreakdown() {
        CategoryResponse resCat = new CategoryResponse(
            "cat-1", "RES", "Resistors", null, true, 2, 2, Instant.now(), Instant.now()
        );
        CategoryResponse mcuCat = new CategoryResponse(
            "cat-2", "MCU", "Microcontrollers", null, true, 1, 1, Instant.now(), Instant.now()
        );

        ComponentResponse healthy = component("cmp-1", "RES-10K", "10k Resistor", "cat-1", "RES", "Resistors", 50, 10, false, true);
        ComponentResponse low = component("cmp-2", "RES-1K", "1k Resistor", "cat-1", "RES", "Resistors", 4, 15, true, true);
        ComponentResponse out = component("cmp-3", "MCU-ESP32", "ESP32 Module", "cat-2", "MCU", "Microcontrollers", 0, 5, true, true);

        StockMovementResponse m1 = new StockMovementResponse(
            "mov-1", "cmp-1", "RES-10K", "10k Resistor", "pcs", StockMovementType.RECEIPT,
            50, 50, 0, 50, "RECEIPT", "GRN-1", null, null, "gana", "STOREKEEPER", Instant.now()
        );
        StockMovementResponse m2 = new StockMovementResponse(
            "mov-2", "cmp-3", "MCU-ESP32", "ESP32 Module", "pcs", StockMovementType.ISSUE,
            -5, 5, 5, 0, "ISSUE", "WO-1", null, null, "gana", "STOREKEEPER", Instant.now()
        );

        when(categoryService.list(null, "ALL")).thenReturn(List.of(resCat, mcuCat));
        when(componentService.list(null, null, "ALL", false)).thenReturn(List.of(healthy, low, out));
        when(stockService.listMovements(null, null, null, null, null, null)).thenReturn(List.of(m1, m2));

        InventoryDashboardResponse dashboard = reportingService.getDashboard();

        assertThat(dashboard.totalCategories()).isEqualTo(2);
        assertThat(dashboard.activeComponents()).isEqualTo(3);
        assertThat(dashboard.totalUnitsOnHand()).isEqualTo(54L);
        assertThat(dashboard.lowStockCount()).isEqualTo(2);
        assertThat(dashboard.outOfStockCount()).isEqualTo(1);
        assertThat(dashboard.lowStockItems()).hasSize(2);
        assertThat(dashboard.lowStockItems().getFirst().partNumber()).isEqualTo("MCU-ESP32");
        assertThat(dashboard.lowStockItems().getFirst().outOfStock()).isTrue();
        assertThat(dashboard.lowStockItems().get(1).shortfall()).isEqualTo(11);
        assertThat(dashboard.movementCountsByType())
            .containsEntry("RECEIPT", 1L)
            .containsEntry("ISSUE", 1L)
            .containsEntry("RETURN", 0L);
        assertThat(dashboard.categoryBreakdown()).hasSize(2);
    }

    @Test
    void exportInventoryCsvQuotesCommasAndNeutralizesFormulas() {
        ComponentResponse cmp = new ComponentResponse(
            "cmp-1", "RES-10K", "Resistor, 10k", "cat-1", "RES", "Resistors", true,
            "Yageo", "0603", "pcs", "Rack A, Bin 1", 10, 4, true,
            Map.of("Resistance", "10k"), "=CMD()", true, Instant.now(), Instant.parse("2026-12-01T10:00:00Z")
        );
        when(componentService.list("10k", "cat-1", "ACTIVE", true)).thenReturn(List.of(cmp));

        String csv = reportingService.exportInventoryCsv("10k", "cat-1", "ACTIVE", true);

        assertThat(csv).contains("Part Number,Name,Category Code");
        assertThat(csv).contains("\"Resistor, 10k\"");
        assertThat(csv).contains("\"Rack A, Bin 1\"");
        assertThat(csv).contains("'=CMD()");
        assertThat(csv).contains(",4,10,YES,ACTIVE,");
    }

    @Test
    void exportMovementsCsvIncludesSignedDeltaAndMetadata() {
        StockMovementResponse mov = new StockMovementResponse(
            "mov-1", "cmp-1", "RES-10K", "10k Resistor", "pcs", StockMovementType.ISSUE,
            -5, 5, 20, 15, "ISSUE", "WO-10", null, "Lab, prototype", "gana", "STOREKEEPER",
            Instant.parse("2026-12-01T12:00:00Z")
        );
        when(stockService.listMovements("cmp-1", "ISSUE", "gana", null, null, null)).thenReturn(List.of(mov));

        String csv = reportingService.exportMovementsCsv("cmp-1", "ISSUE", "gana", null, null, null);

        assertThat(csv).contains("Movement ID,Occurred At,Type,Part Number");
        assertThat(csv).contains(",-5,5,20,15,ISSUE,WO-10,");
        assertThat(csv).contains("\"Lab, prototype\"");
    }

    private static ComponentResponse component(
        String id,
        String partNumber,
        String name,
        String catId,
        String catCode,
        String catName,
        int stock,
        int threshold,
        boolean lowStock,
        boolean active
    ) {
        return new ComponentResponse(
            id, partNumber, name, catId, catCode, catName, true, "Yageo", "0603", "pcs",
            "Bin 1", threshold, stock, lowStock, Map.of(), null, active, Instant.now(), Instant.now()
        );
    }
}
