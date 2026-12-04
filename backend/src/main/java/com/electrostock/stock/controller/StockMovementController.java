package com.electrostock.stock.controller;

import com.electrostock.stock.dto.BatchStockMovementRequest;
import com.electrostock.stock.dto.StockAdjustmentRequest;
import com.electrostock.stock.dto.StockIssueRequest;
import com.electrostock.stock.dto.StockMovementResponse;
import com.electrostock.stock.dto.StockReceiptRequest;
import com.electrostock.stock.dto.StockReconciliationResponse;
import com.electrostock.stock.dto.StockReturnRequest;
import com.electrostock.stock.service.StockAuthorizationService;
import com.electrostock.stock.service.StockService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stock")
public class StockMovementController {

    private final StockService stockService;
    private final StockAuthorizationService authorizationService;

    public StockMovementController(
        StockService stockService,
        StockAuthorizationService authorizationService
    ) {
        this.stockService = stockService;
        this.authorizationService = authorizationService;
    }

    @PostMapping("/receipts")
    @ResponseStatus(HttpStatus.CREATED)
    public StockMovementResponse recordReceipt(
        @Valid @RequestBody StockReceiptRequest request,
        HttpServletRequest servletRequest
    ) {
        return stockService.recordReceipt(request, authorizationService.resolveActor(servletRequest));
    }

    @PostMapping("/issues")
    @ResponseStatus(HttpStatus.CREATED)
    public StockMovementResponse recordIssue(
        @Valid @RequestBody StockIssueRequest request,
        HttpServletRequest servletRequest
    ) {
        return stockService.recordIssue(request, authorizationService.resolveActor(servletRequest));
    }

    @PostMapping("/returns")
    @ResponseStatus(HttpStatus.CREATED)
    public StockMovementResponse recordReturn(
        @Valid @RequestBody StockReturnRequest request,
        HttpServletRequest servletRequest
    ) {
        return stockService.recordReturn(request, authorizationService.resolveActor(servletRequest));
    }

    @PostMapping("/adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    public StockMovementResponse recordAdjustment(
        @Valid @RequestBody StockAdjustmentRequest request,
        HttpServletRequest servletRequest
    ) {
        return stockService.recordAdjustment(request, authorizationService.resolveActor(servletRequest));
    }

    @PostMapping("/batch")
    @ResponseStatus(HttpStatus.CREATED)
    public List<StockMovementResponse> recordBatch(
        @Valid @RequestBody BatchStockMovementRequest request,
        HttpServletRequest servletRequest
    ) {
        return stockService.executeBatch(request, authorizationService.resolveActor(servletRequest));
    }

    @GetMapping("/movements")
    public List<StockMovementResponse> listMovements(
        @RequestParam(required = false) String componentId,
        @RequestParam(required = false) String movementType,
        @RequestParam(required = false) String performedBy,
        @RequestParam(required = false) String search,
        @RequestParam(required = false) Instant from,
        @RequestParam(required = false) Instant to
    ) {
        return stockService.listMovements(componentId, movementType, performedBy, search, from, to);
    }

    @GetMapping("/movements/{id}")
    public StockMovementResponse getMovementById(@PathVariable String id) {
        return stockService.getMovementById(id);
    }

    @GetMapping("/components/{componentId}/reconcile")
    public StockReconciliationResponse reconcileComponent(@PathVariable String componentId) {
        return stockService.reconcileComponent(componentId);
    }
}
