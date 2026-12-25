package com.electrostock.reporting;

import com.electrostock.catalog.exception.CatalogExceptionHandler;
import com.electrostock.reporting.controller.InventoryReportController;
import com.electrostock.reporting.dto.InventoryDashboardResponse;
import com.electrostock.reporting.service.InventoryReportingService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = InventoryReportController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(CatalogExceptionHandler.class)
class InventoryReportControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private InventoryReportingService reportingService;

    @Test
    void returnsDashboardSummary() throws Exception {
        InventoryDashboardResponse dashboard = new InventoryDashboardResponse(
            2, 2, 5, 4, 1, 120L, 1, 0, 8,
            Map.of("RECEIPT", 5L, "ISSUE", 3L),
            List.of(),
            List.of(),
            List.of()
        );
        when(reportingService.getDashboard()).thenReturn(dashboard);

        mvc.perform(get("/api/reports/dashboard"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalUnitsOnHand").value(120))
            .andExpect(jsonPath("$.lowStockCount").value(1));
    }

    @Test
    void downloadsFilteredInventoryAndMovementCsv() throws Exception {
        when(reportingService.exportInventoryCsv("RES", "cat-1", "ACTIVE", true))
            .thenReturn("Part Number,Name\r\nRES-10K,10k Resistor\r\n");
        when(reportingService.exportMovementsCsv("cmp-1", "ISSUE", "gana", null, null, null))
            .thenReturn("Movement ID,Type\r\nmov-1,ISSUE\r\n");

        mvc.perform(get("/api/reports/inventory/csv")
                .param("search", "RES")
                .param("categoryId", "cat-1")
                .param("status", "ACTIVE")
                .param("lowStockOnly", "true"))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", containsString("text/csv")))
            .andExpect(header().string("Content-Disposition", containsString("electrostock-inventory-")))
            .andExpect(content().string(containsString("RES-10K,10k Resistor")));

        mvc.perform(get("/api/reports/movements/csv")
                .param("componentId", "cmp-1")
                .param("movementType", "ISSUE")
                .param("performedBy", "gana"))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", containsString("text/csv")))
            .andExpect(header().string("Content-Disposition", containsString("electrostock-stock-movements-")))
            .andExpect(content().string(containsString("mov-1,ISSUE")));
    }
}
