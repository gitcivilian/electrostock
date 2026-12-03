package com.electrostock.reporting.controller;

import com.electrostock.reporting.dto.InventoryDashboardResponse;
import com.electrostock.reporting.service.InventoryReportingService;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reports")
public class InventoryReportController {

    private static final MediaType TEXT_CSV_UTF8 = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final InventoryReportingService reportingService;

    public InventoryReportController(InventoryReportingService reportingService) {
        this.reportingService = reportingService;
    }

    @GetMapping("/dashboard")
    public InventoryDashboardResponse getDashboard() {
        return reportingService.getDashboard();
    }

    @GetMapping("/inventory/csv")
    public ResponseEntity<byte[]> downloadInventoryCsv(
        @RequestParam(required = false) String search,
        @RequestParam(required = false) String categoryId,
        @RequestParam(required = false, defaultValue = "ALL") String status,
        @RequestParam(required = false, defaultValue = "false") boolean lowStockOnly
    ) {
        String csv = reportingService.exportInventoryCsv(search, categoryId, status, lowStockOnly);
        String filename = "electrostock-inventory-" + LocalDate.now(ZoneOffset.UTC) + ".csv";
        return csvResponse(csv, filename);
    }

    @GetMapping("/movements/csv")
    public ResponseEntity<byte[]> downloadMovementsCsv(
        @RequestParam(required = false) String componentId,
        @RequestParam(required = false) String movementType,
        @RequestParam(required = false) String performedBy,
        @RequestParam(required = false) String search,
        @RequestParam(required = false) Instant from,
        @RequestParam(required = false) Instant to
    ) {
        String csv = reportingService.exportMovementsCsv(componentId, movementType, performedBy, search, from, to);
        String filename = "electrostock-stock-movements-" + LocalDate.now(ZoneOffset.UTC) + ".csv";
        return csvResponse(csv, filename);
    }

    private static ResponseEntity<byte[]> csvResponse(String csv, String filename) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(TEXT_CSV_UTF8);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        return ResponseEntity.ok()
            .headers(headers)
            .body(csv.getBytes(StandardCharsets.UTF_8));
    }
}
