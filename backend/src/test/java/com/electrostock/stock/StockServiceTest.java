package com.electrostock.stock;

import com.electrostock.catalog.exception.BusinessRuleException;
import com.electrostock.catalog.exception.DuplicateResourceException;
import com.electrostock.catalog.exception.ForbiddenOperationException;
import com.electrostock.catalog.model.Component;
import com.electrostock.catalog.repository.ComponentRepository;
import com.electrostock.stock.dto.BatchStockItemRequest;
import com.electrostock.stock.dto.BatchStockMovementRequest;
import com.electrostock.stock.dto.StockAdjustmentRequest;
import com.electrostock.stock.dto.StockIssueRequest;
import com.electrostock.stock.dto.StockMovementResponse;
import com.electrostock.stock.dto.StockReceiptRequest;
import com.electrostock.stock.dto.StockReconciliationResponse;
import com.electrostock.stock.dto.StockReturnRequest;
import com.electrostock.stock.model.StockActor;
import com.electrostock.stock.model.StockMovement;
import com.electrostock.stock.model.StockMovementType;
import com.electrostock.stock.model.StockRole;
import com.electrostock.stock.repository.StockMovementRepository;
import com.electrostock.stock.service.StockAuthorizationService;
import com.electrostock.stock.service.StockService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StockServiceTest {

    @Mock
    private ComponentRepository componentRepository;

    @Mock
    private StockMovementRepository stockMovementRepository;

    @Mock
    private MongoTemplate mongoTemplate;

    private StockService stockService;

    @BeforeEach
    void setUp() {
        stockService = new StockService(
            componentRepository,
            stockMovementRepository,
            mongoTemplate,
            new StockAuthorizationService()
        );
    }

    @Test
    void recordReceiptIncreasesStockAndSavesLedgerEntry() {
        Component activeComponent = component("cmp-1", "RES-10K-0603", "10k Resistor", "pcs", true, 10);
        Component updatedComponent = component("cmp-1", "RES-10K-0603", "10k Resistor", "pcs", true, 35);

        when(componentRepository.findById("cmp-1")).thenReturn(Optional.of(activeComponent));
        when(mongoTemplate.findAndModify(
            any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Component.class)
        )).thenReturn(updatedComponent);
        when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(invocation -> {
            StockMovement saved = invocation.getArgument(0);
            saved.setId("mov-1");
            return saved;
        });

        StockMovementResponse response = stockService.recordReceipt(
            new StockReceiptRequest("cmp-1", 25, "PURCHASE", "PO-101", null, "Initial batch"),
            new StockActor("gana", StockRole.STOREKEEPER)
        );

        assertThat(response.id()).isEqualTo("mov-1");
        assertThat(response.movementType()).isEqualTo(StockMovementType.RECEIPT);
        assertThat(response.quantityDelta()).isEqualTo(25);
        assertThat(response.quantity()).isEqualTo(25);
        assertThat(response.balanceBefore()).isEqualTo(10);
        assertThat(response.balanceAfter()).isEqualTo(35);
        assertThat(response.performedBy()).isEqualTo("gana");
        assertThat(response.performedByRole()).isEqualTo("STOREKEEPER");
    }

    @Test
    void verifiedGoodsReceiptRejectsDuplicateDeliveryReference() {
        when(stockMovementRepository.existsByIdempotencyKey("GOODS_RECEIPT:GRN-2026-01:cmp-1"))
            .thenReturn(true);

        assertThatThrownBy(() -> stockService.recordVerifiedGoodsReceipt(
            "cmp-1", 20, "GRN-2026-01", "proc1", StockRole.PROCUREMENT_OFFICER, "Verified delivery"
        ))
            .isInstanceOf(DuplicateResourceException.class)
            .hasMessageContaining("GOODS_RECEIPT:GRN-2026-01:cmp-1");

        verify(mongoTemplate, never()).findAndModify(
            any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Component.class)
        );
    }

    @Test
    void recordIssuePreventsInsufficientStockAndWritesNoLedger() {
        Component activeComponent = component("cmp-1", "RES-10K-0603", "10k Resistor", "pcs", true, 5);
        when(componentRepository.findById("cmp-1")).thenReturn(Optional.of(activeComponent));
        when(mongoTemplate.findAndModify(
            any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Component.class)
        )).thenReturn(null);

        assertThatThrownBy(() -> stockService.recordIssue(
            new StockIssueRequest("cmp-1", 12, "WO-55", "Lab build"),
            new StockActor("store1", StockRole.STOREKEEPER)
        ))
            .isInstanceOf(BusinessRuleException.class)
            .satisfies(ex -> assertThat(((BusinessRuleException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT))
            .hasMessageContaining("Insufficient stock");

        verify(stockMovementRepository, never()).save(any());
    }

    @Test
    void recordReturnIncreasesBalanceWithReason() {
        Component activeComponent = component("cmp-1", "RES-10K-0603", "10k Resistor", "pcs", true, 8);
        Component updatedComponent = component("cmp-1", "RES-10K-0603", "10k Resistor", "pcs", true, 12);

        when(componentRepository.findById("cmp-1")).thenReturn(Optional.of(activeComponent));
        when(mongoTemplate.findAndModify(
            any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Component.class)
        )).thenReturn(updatedComponent);
        when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(invocation -> {
            StockMovement saved = invocation.getArgument(0);
            saved.setId("mov-ret-1");
            return saved;
        });

        StockMovementResponse response = stockService.recordReturn(
            new StockReturnRequest("cmp-1", 4, "RET-10", "Unused prototype spares"),
            new StockActor("store1", StockRole.STOREKEEPER)
        );

        assertThat(response.movementType()).isEqualTo(StockMovementType.RETURN);
        assertThat(response.balanceBefore()).isEqualTo(8);
        assertThat(response.balanceAfter()).isEqualTo(12);
        assertThat(response.reason()).isEqualTo("Unused prototype spares");
    }

    @Test
    void recordAdjustmentRequiresAdminOrStorekeeperRole() {
        assertThatThrownBy(() -> stockService.recordAdjustment(
            new StockAdjustmentRequest("cmp-1", -2, "AUD-1", "Damaged units"),
            new StockActor("req1", StockRole.REQUESTER)
        ))
            .isInstanceOf(ForbiddenOperationException.class);

        assertThatThrownBy(() -> stockService.recordAdjustment(
            new StockAdjustmentRequest("cmp-1", -2, "AUD-1", "Damaged units"),
            new StockActor("anon", null)
        ))
            .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void recordAdjustmentAllowsAdminAndRejectsZeroDelta() {
        assertThatThrownBy(() -> stockService.recordAdjustment(
            new StockAdjustmentRequest("cmp-1", 0, "AUD-1", "No-op"),
            new StockActor("admin1", StockRole.ADMIN)
        ))
            .isInstanceOf(BusinessRuleException.class)
            .satisfies(ex -> assertThat(((BusinessRuleException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        Component activeComponent = component("cmp-1", "RES-10K-0603", "10k Resistor", "pcs", true, 20);
        Component updatedComponent = component("cmp-1", "RES-10K-0603", "10k Resistor", "pcs", true, 17);
        when(componentRepository.findById("cmp-1")).thenReturn(Optional.of(activeComponent));
        when(mongoTemplate.findAndModify(
            any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Component.class)
        )).thenReturn(updatedComponent);
        when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(invocation -> invocation.getArgument(0));

        StockMovementResponse response = stockService.recordAdjustment(
            new StockAdjustmentRequest("cmp-1", -3, "AUD-1", "Cycle count reconciliation"),
            new StockActor("admin1", StockRole.ADMIN)
        );

        assertThat(response.movementType()).isEqualTo(StockMovementType.ADJUSTMENT);
        assertThat(response.quantityDelta()).isEqualTo(-3);
        assertThat(response.quantity()).isEqualTo(3);
        assertThat(response.balanceBefore()).isEqualTo(20);
        assertThat(response.balanceAfter()).isEqualTo(17);
        assertThat(response.performedByRole()).isEqualTo("ADMIN");
    }

    @Test
    void rejectsInactiveComponent() {
        Component inactive = component("cmp-1", "RES-10K-0603", "10k Resistor", "pcs", false, 10);
        when(componentRepository.findById("cmp-1")).thenReturn(Optional.of(inactive));

        assertThatThrownBy(() -> stockService.recordReceipt(
            new StockReceiptRequest("cmp-1", 5, null, null, null, null),
            new StockActor("store1", StockRole.STOREKEEPER)
        ))
            .isInstanceOf(BusinessRuleException.class)
            .satisfies(ex -> assertThat(((BusinessRuleException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT))
            .hasMessageContaining("inactive");
    }

    @Test
    void rollsBackComponentBalanceIfLedgerSaveFails() {
        Component activeComponent = component("cmp-1", "RES-10K-0603", "10k Resistor", "pcs", true, 10);
        Component updatedComponent = component("cmp-1", "RES-10K-0603", "10k Resistor", "pcs", true, 20);
        when(componentRepository.findById("cmp-1")).thenReturn(Optional.of(activeComponent));
        when(mongoTemplate.findAndModify(
            any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Component.class)
        )).thenReturn(updatedComponent);
        when(stockMovementRepository.save(any(StockMovement.class))).thenThrow(new IllegalStateException("DB write failed"));

        assertThatThrownBy(() -> stockService.recordReceipt(
            new StockReceiptRequest("cmp-1", 10, null, null, null, null),
            new StockActor("store1", StockRole.STOREKEEPER)
        ))
            .isInstanceOf(IllegalStateException.class);

        ArgumentCaptor<Update> rollbackCaptor = ArgumentCaptor.forClass(Update.class);
        verify(mongoTemplate).updateFirst(any(Query.class), rollbackCaptor.capture(), eq(Component.class));
        assertThat(rollbackCaptor.getValue().getUpdateObject().toJson()).contains("-10");
    }

    @Test
    void transactionalServiceCommitsAndRollsBackViaPlatformTransactionManager() {
        PlatformTransactionManager txManager = org.mockito.Mockito.mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        StockService transactionalService = new StockService(
            componentRepository,
            stockMovementRepository,
            mongoTemplate,
            new StockAuthorizationService(),
            new TransactionTemplate(txManager)
        );

        Component active1 = component("cmp-1", "RES-10K", "10k Resistor", "pcs", true, 20);
        Component active2 = component("cmp-2", "CAP-100N", "100nF Cap", "pcs", true, 2);
        Component updated1 = component("cmp-1", "RES-10K", "10k Resistor", "pcs", true, 15);

        when(componentRepository.findById("cmp-1")).thenReturn(Optional.of(active1));
        when(componentRepository.findById("cmp-2")).thenReturn(Optional.of(active2));
        when(mongoTemplate.findAndModify(
            any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Component.class)
        )).thenReturn(updated1, (Component) null);
        when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(invocation -> {
            StockMovement m = invocation.getArgument(0);
            m.setId("mov-tx-1");
            return m;
        });

        BatchStockMovementRequest batch = new BatchStockMovementRequest(
            StockMovementType.ISSUE,
            "WO-2026-1",
            "Lab build",
            List.of(
                new BatchStockItemRequest("cmp-1", 5),
                new BatchStockItemRequest("cmp-2", 10)
            )
        );

        assertThatThrownBy(() -> transactionalService.executeBatch(
            batch, new StockActor("store1", StockRole.STOREKEEPER)
        ))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("Insufficient stock");

        verify(txManager).rollback(any());
        verify(txManager, never()).commit(any());
    }

    @Test
    void batchRejectsDuplicateComponents() {
        BatchStockMovementRequest duplicateBatch = new BatchStockMovementRequest(
            StockMovementType.ISSUE,
            "WO-2",
            null,
            List.of(
                new BatchStockItemRequest("cmp-1", 2),
                new BatchStockItemRequest("cmp-1", 3)
            )
        );

        assertThatThrownBy(() -> stockService.executeBatch(
            duplicateBatch, new StockActor("store1", StockRole.STOREKEEPER)
        ))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("unique component ID");
    }

    @Test
    void reconcileComponentVerifiesBalancedAndMismatchedLedgers() {
        Component comp = component("cmp-1", "RES-10K", "10k Resistor", "pcs", true, 15);
        when(componentRepository.findById("cmp-1")).thenReturn(Optional.of(comp));

        StockMovement m1 = new StockMovement();
        m1.setQuantityDelta(20);
        m1.setBalanceBefore(0);
        m1.setBalanceAfter(20);
        m1.setOccurredAt(Instant.parse("2026-12-01T10:00:00Z"));

        StockMovement m2 = new StockMovement();
        m2.setQuantityDelta(-5);
        m2.setBalanceBefore(20);
        m2.setBalanceAfter(15);
        m2.setOccurredAt(Instant.parse("2026-12-01T11:00:00Z"));

        when(stockMovementRepository.findByComponentIdOrderByOccurredAtAsc("cmp-1"))
            .thenReturn(List.of(m1, m2));

        StockReconciliationResponse balanced = stockService.reconcileComponent("cmp-1");
        assertThat(balanced.balanced()).isTrue();
        assertThat(balanced.currentStock()).isEqualTo(15);
        assertThat(balanced.ledgerCalculatedStock()).isEqualTo(15);
        assertThat(balanced.movementCount()).isEqualTo(2);

        comp.setCurrentStock(99);
        StockReconciliationResponse mismatched = stockService.reconcileComponent("cmp-1");
        assertThat(mismatched.balanced()).isFalse();
        assertThat(mismatched.currentStock()).isEqualTo(99);
        assertThat(mismatched.ledgerCalculatedStock()).isEqualTo(15);
    }

    private static Component component(
        String id,
        String partNumber,
        String name,
        String unit,
        boolean active,
        int currentStock
    ) {
        Component component = new Component();
        component.setId(id);
        component.setPartNumber(partNumber);
        component.setName(name);
        component.setUnit(unit);
        component.setActive(active);
        component.setCurrentStock(currentStock);
        return component;
    }
}
