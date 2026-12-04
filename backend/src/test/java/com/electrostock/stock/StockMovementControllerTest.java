package com.electrostock.stock;

import com.electrostock.catalog.exception.BusinessRuleException;
import com.electrostock.catalog.exception.CatalogExceptionHandler;
import com.electrostock.catalog.exception.ForbiddenOperationException;
import com.electrostock.stock.controller.StockMovementController;
import com.electrostock.stock.dto.StockMovementResponse;
import com.electrostock.stock.dto.StockReconciliationResponse;
import com.electrostock.stock.model.StockActor;
import com.electrostock.stock.model.StockMovementType;
import com.electrostock.stock.model.StockRole;
import com.electrostock.stock.service.StockAuthorizationService;
import com.electrostock.stock.service.StockService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = StockMovementController.class, properties = "STOCK_LOCAL_OPERATOR_TOKEN=" + StockMovementControllerTest.TOKEN)
@Import({CatalogExceptionHandler.class, StockAuthorizationService.class})
class StockMovementControllerTest {
    static final String TOKEN = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private StockService stockService;

    @Test
    void recordsReceiptIssueReturnAndAdjustment() throws Exception {
        StockMovementResponse receipt = movement("mov-1", StockMovementType.RECEIPT, 50, 0, 50, "PROCUREMENT_OFFICER");
        StockMovementResponse issue = movement("mov-2", StockMovementType.ISSUE, -10, 50, 40, "STOREKEEPER");
        StockMovementResponse ret = movement("mov-3", StockMovementType.RETURN, 4, 40, 44, "STOREKEEPER");
        StockMovementResponse adjustment = movement("mov-4", StockMovementType.ADJUSTMENT, -2, 44, 42, "ADMIN");

        when(stockService.recordReceipt(any(), eq(new StockActor("proc-1", StockRole.PROCUREMENT_OFFICER))))
            .thenReturn(receipt);
        when(stockService.recordIssue(any(), eq(new StockActor("local-stock-operator", StockRole.STOREKEEPER))))
            .thenReturn(issue);
        when(stockService.recordReturn(any(), any())).thenReturn(ret);
        when(stockService.recordAdjustment(any(), eq(new StockActor("admin-1", StockRole.ADMIN))))
            .thenReturn(adjustment);

        mvc.perform(post("/api/stock/receipts")
                .principal(() -> "proc-1").with(request -> {
                    request.addUserRole("PROCUREMENT_OFFICER");
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"componentId\":\"cmp-1\",\"quantity\":50,\"referenceNumber\":\"GRN-1\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.movementType").value("RECEIPT"))
            .andExpect(jsonPath("$.balanceAfter").value(50));

        mvc.perform(post("/api/stock/issues")
                .header("Authorization", "Bearer " + TOKEN)
                .header("X-Actor-Role", "ADMIN")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"componentId\":\"cmp-1\",\"quantity\":10,\"referenceNumber\":\"WO-1\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.movementType").value("ISSUE"))
            .andExpect(jsonPath("$.balanceAfter").value(40));

        mvc.perform(post("/api/stock/returns")
                .header("Authorization", "Bearer " + TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"componentId\":\"cmp-1\",\"quantity\":4,\"reason\":\"Unused spares\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.movementType").value("RETURN"))
            .andExpect(jsonPath("$.balanceAfter").value(44));

        mvc.perform(post("/api/stock/adjustments")
                .principal(() -> "admin-1").with(request -> {
                    request.addUserRole("ADMIN");
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"componentId\":\"cmp-1\",\"quantityDelta\":-2,\"reason\":\"Damaged in bin\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.movementType").value("ADJUSTMENT"))
            .andExpect(jsonPath("$.balanceAfter").value(42));
    }

    @Test
    void returnsForbiddenWhenUnauthorizedForAdjustment() throws Exception {
        when(stockService.recordAdjustment(any(), any()))
            .thenThrow(new ForbiddenOperationException("Manual stock adjustments require ADMIN or STOREKEEPER authorization."));

        mvc.perform(post("/api/stock/adjustments")
                .principal(() -> "requester-1").with(request -> {
                    request.addUserRole("REQUESTER");
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"componentId\":\"cmp-1\",\"quantityDelta\":-1,\"reason\":\"Audit fix\"}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.detail").value("Manual stock adjustments require ADMIN or STOREKEEPER authorization."));
    }

    @Test
    void rejectsUnverifiedStockWriters() throws Exception {
        var write = post("/api/stock/receipts").contentType(MediaType.APPLICATION_JSON)
            .content("{\"componentId\":\"cmp-1\",\"quantity\":1}");
        mvc.perform(write).andExpect(status().isUnauthorized());
        mvc.perform(write.header("X-Actor-Role", "ADMIN"))
            .andExpect(status().isUnauthorized());
        mvc.perform(write.header("Authorization", "Bearer wrong"))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/stock/receipts")
                .header("Authorization", "Bearer " + TOKEN)
                .with(request -> {
                    request.setRemoteAddr("192.0.2.10");
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"componentId\":\"cmp-1\",\"quantity\":1}"))
            .andExpect(status().isUnauthorized());
        verifyNoInteractions(stockService);
    }

    @Test
    void returnsBadRequestOnMissingReturnReasonOrInvalidReceiptQuantity() throws Exception {
        mvc.perform(post("/api/stock/returns")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"componentId\":\"cmp-1\",\"quantity\":3,\"reason\":\"\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors").isArray());

        mvc.perform(post("/api/stock/receipts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"componentId\":\"cmp-1\",\"quantity\":0}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    void returnsConflictOnInsufficientStockAndListsMovements() throws Exception {
        when(stockService.recordIssue(any(), any()))
            .thenThrow(new BusinessRuleException(HttpStatus.CONFLICT, "Insufficient stock for 'RES-10K'."));
        when(stockService.listMovements("cmp-1", "ISSUE", null, null, null, null))
            .thenReturn(List.of(movement("mov-2", StockMovementType.ISSUE, -10, 50, 40, "STOREKEEPER")));

        mvc.perform(post("/api/stock/issues")
                .header("Authorization", "Bearer " + TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"componentId\":\"cmp-1\",\"quantity\":99}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("Insufficient stock for 'RES-10K'."));

        mvc.perform(get("/api/stock/movements").param("componentId", "cmp-1").param("movementType", "ISSUE"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value("mov-2"))
            .andExpect(jsonPath("$[0].movementType").value("ISSUE"));
    }

    @Test
    void recordsAtomicBatchAndReconcilesComponentLedger() throws Exception {
        StockMovementResponse batchLine1 = movement("mov-b1", StockMovementType.ISSUE, -5, 20, 15, "STOREKEEPER");
        when(stockService.executeBatch(any(), any())).thenReturn(List.of(batchLine1));
        when(stockService.reconcileComponent("cmp-1")).thenReturn(
            new StockReconciliationResponse("cmp-1", "RES-10K-0603", "10k Resistor", "pcs", 15, 15, 2, true, Instant.now())
        );

        mvc.perform(post("/api/stock/batch")
                .header("Authorization", "Bearer " + TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"movementType\":\"ISSUE\",\"referenceNumber\":\"WO-9\",\"items\":[{\"componentId\":\"cmp-1\",\"quantity\":5}]}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$[0].id").value("mov-b1"))
            .andExpect(jsonPath("$[0].balanceAfter").value(15));

        mvc.perform(get("/api/stock/components/cmp-1/reconcile"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.balanced").value(true))
            .andExpect(jsonPath("$.currentStock").value(15))
            .andExpect(jsonPath("$.ledgerCalculatedStock").value(15));

        mvc.perform(get("/api/stock/movements").param("from", "invalid-timestamp"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("Invalid value for parameter 'from'."));
    }

    private static StockMovementResponse movement(
        String id,
        StockMovementType type,
        int delta,
        int before,
        int after,
        String role
    ) {
        return new StockMovementResponse(
            id,
            "cmp-1",
            "RES-10K-0603",
            "10k Resistor",
            "pcs",
            type,
            delta,
            Math.abs(delta),
            before,
            after,
            type.name(),
            "REF-1",
            null,
            "Test movement",
            "tester",
            role,
            Instant.now()
        );
    }
}
