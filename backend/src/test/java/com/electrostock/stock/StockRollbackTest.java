package com.electrostock.stock;

import com.electrostock.catalog.exception.BusinessRuleException;
import com.electrostock.catalog.exception.DuplicateResourceException;
import com.electrostock.catalog.model.Component;
import com.electrostock.catalog.repository.ComponentRepository;
import com.electrostock.stock.dto.BatchStockItemRequest;
import com.electrostock.stock.dto.BatchStockMovementRequest;
import com.electrostock.stock.dto.StockMovementResponse;
import com.electrostock.stock.dto.StockReceiptRequest;
import com.electrostock.stock.dto.StockReconciliationResponse;
import com.electrostock.stock.model.StockActor;
import com.electrostock.stock.model.StockMovement;
import com.electrostock.stock.model.StockMovementType;
import com.electrostock.stock.model.StockRole;
import com.electrostock.stock.repository.StockMovementRepository;
import com.electrostock.stock.service.StockAuthorizationService;
import com.electrostock.stock.service.StockService;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StockRollbackTest {

    @Test
    void transactionalSingleMovementRollsBackOnDuplicateKeyException() {
        ComponentRepository componentRepository = mock(ComponentRepository.class);
        StockMovementRepository movementRepository = mock(StockMovementRepository.class);
        MongoTemplate mongoTemplate = mock(MongoTemplate.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        Component existing = activeComponent("cmp-1", "RES-10K", 10);
        Component updated = activeComponent("cmp-1", "RES-10K", 30);
        updated.setLedgerSequence(1L);

        when(componentRepository.findById("cmp-1")).thenReturn(Optional.of(existing));
        when(mongoTemplate.findAndModify(
            any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Component.class)
        )).thenReturn(updated);
        when(movementRepository.save(any(StockMovement.class))).thenThrow(new DuplicateKeyException("dup key"));

        StockService service = new StockService(
            componentRepository,
            movementRepository,
            mongoTemplate,
            new StockAuthorizationService(),
            new TransactionTemplate(txManager)
        );

        assertThatThrownBy(() -> service.recordReceipt(
            new StockReceiptRequest("cmp-1", 20, "RECEIPT", "GRN-1", "KEY-1", null),
            new StockActor("store1", StockRole.STOREKEEPER)
        ))
            .isInstanceOf(DuplicateResourceException.class)
            .hasMessageContaining("KEY-1");

        verify(txManager).rollback(any());
        verify(txManager, never()).commit(any());
    }

    @Test
    void transactionalBatchCommitsWhenAllLinesSucceed() {
        ComponentRepository componentRepository = mock(ComponentRepository.class);
        StockMovementRepository movementRepository = mock(StockMovementRepository.class);
        MongoTemplate mongoTemplate = mock(MongoTemplate.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        Component c1 = activeComponent("cmp-1", "RES-10K", 20);
        Component c2 = activeComponent("cmp-2", "CAP-100N", 15);
        Component u1 = activeComponent("cmp-1", "RES-10K", 15);
        u1.setLedgerSequence(1L);
        Component u2 = activeComponent("cmp-2", "CAP-100N", 10);
        u2.setLedgerSequence(1L);

        when(componentRepository.findById("cmp-1")).thenReturn(Optional.of(c1));
        when(componentRepository.findById("cmp-2")).thenReturn(Optional.of(c2));
        when(mongoTemplate.findAndModify(
            any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Component.class)
        )).thenReturn(u1, u2);
        when(movementRepository.save(any(StockMovement.class))).thenAnswer(inv -> {
            StockMovement m = inv.getArgument(0);
            m.setId("mov-" + m.getComponentId());
            return m;
        });

        StockService service = new StockService(
            componentRepository,
            movementRepository,
            mongoTemplate,
            new StockAuthorizationService(),
            new TransactionTemplate(txManager)
        );

        List<StockMovementResponse> result = service.executeBatch(
            new BatchStockMovementRequest(
                StockMovementType.ISSUE,
                "WO-50",
                "Batch kit",
                List.of(
                    new BatchStockItemRequest("cmp-1", 5),
                    new BatchStockItemRequest("cmp-2", 5)
                )
            ),
            new StockActor("store1", StockRole.STOREKEEPER)
        );

        assertThat(result).hasSize(2);
        verify(txManager).commit(any());
        verify(txManager, never()).rollback(any());
    }

    @Test
    void standaloneCompensatingBatchRollbackRestoresAllBalancesAndDeletesTempLedgerEntries() {
        Map<String, Component> components = new HashMap<>();
        components.put("cmp-1", activeComponent("cmp-1", "RES-10K", 0));
        components.put("cmp-2", activeComponent("cmp-2", "CAP-100N", 0));
        components.put("cmp-3", activeComponent("cmp-3", "MCU-ESP32", 0));

        Map<String, StockMovement> ledger = new HashMap<>();
        AtomicInteger seq = new AtomicInteger();

        ComponentRepository componentRepository = mock(ComponentRepository.class);
        when(componentRepository.findById(any())).thenAnswer(inv -> Optional.ofNullable(components.get(inv.getArgument(0))));

        StockMovementRepository movementRepository = mock(StockMovementRepository.class);
        when(movementRepository.save(any(StockMovement.class))).thenAnswer(inv -> {
            StockMovement m = inv.getArgument(0);
            m.setId("mov-" + seq.incrementAndGet());
            ledger.put(m.getId(), m);
            return m;
        });
        org.mockito.Mockito.doAnswer(inv -> {
            ledger.remove(inv.getArgument(0));
            return null;
        }).when(movementRepository).deleteById(any());
        when(movementRepository.findByComponentIdOrderByOccurredAtAsc(any())).thenAnswer(inv -> {
            String cid = inv.getArgument(0);
            return ledger.values().stream()
                .filter(m -> cid.equals(m.getComponentId()))
                .sorted(Comparator.comparingLong(StockMovement::getSequenceNumber))
                .toList();
        });

        MongoTemplate mongoTemplate = mock(MongoTemplate.class);
        when(mongoTemplate.findAndModify(
            any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Component.class)
        )).thenAnswer(inv -> {
            Query query = inv.getArgument(0);
            Update update = inv.getArgument(1);
            Document qDoc = query.getQueryObject();
            Document incDoc = update.getUpdateObject().get("$inc", Document.class);
            String id = qDoc.getString("_id");
            int delta = incDoc.getInteger("currentStock");
            Component comp = components.get(id);
            if (comp == null || !comp.isActive() || (delta < 0 && comp.getCurrentStock() < Math.abs(delta))) {
                return null;
            }
            comp.setCurrentStock(comp.getCurrentStock() + delta);
            comp.setLedgerSequence(comp.getLedgerSequence() + 1L);
            return comp;
        });
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(Component.class))).thenAnswer(inv -> {
            Query query = inv.getArgument(0);
            Update update = inv.getArgument(1);
            String id = query.getQueryObject().getString("_id");
            Document incDoc = update.getUpdateObject().get("$inc", Document.class);
            int delta = incDoc.getInteger("currentStock");
            Component comp = components.get(id);
            if (comp != null) {
                comp.setCurrentStock(comp.getCurrentStock() + delta);
            }
            return null;
        });

        StockService service = new StockService(
            componentRepository,
            movementRepository,
            mongoTemplate,
            new StockAuthorizationService()
        );

        service.recordReceipt(
            new StockReceiptRequest("cmp-1", 30, "OPENING", "INIT-1", null, "Opening stock"),
            new StockActor("admin", StockRole.ADMIN)
        );
        service.recordReceipt(
            new StockReceiptRequest("cmp-2", 20, "OPENING", "INIT-2", null, "Opening stock"),
            new StockActor("admin", StockRole.ADMIN)
        );
        service.recordReceipt(
            new StockReceiptRequest("cmp-3", 2, "OPENING", "INIT-3", null, "Opening stock"),
            new StockActor("admin", StockRole.ADMIN)
        );

        BatchStockMovementRequest failingBatch = new BatchStockMovementRequest(
            StockMovementType.ISSUE,
            "WO-FAIL",
            "Should roll back completely",
            List.of(
                new BatchStockItemRequest("cmp-1", 10),
                new BatchStockItemRequest("cmp-2", 5),
                new BatchStockItemRequest("cmp-3", 99)
            )
        );

        assertThatThrownBy(() -> service.executeBatch(
            failingBatch, new StockActor("store1", StockRole.STOREKEEPER)
        ))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("Insufficient stock");

        assertThat(components.get("cmp-1").getCurrentStock()).isEqualTo(30);
        assertThat(components.get("cmp-2").getCurrentStock()).isEqualTo(20);
        assertThat(components.get("cmp-3").getCurrentStock()).isEqualTo(2);
        assertThat(ledger).hasSize(3);

        for (String id : new ArrayList<>(components.keySet())) {
            StockReconciliationResponse rec = service.reconcileComponent(id);
            assertThat(rec.balanced()).isTrue();
            assertThat(rec.movementCount()).isEqualTo(1);
        }
    }

    private static Component activeComponent(String id, String partNumber, int stock) {
        Component c = new Component();
        c.setId(id);
        c.setPartNumber(partNumber);
        c.setName(partNumber + " Component");
        c.setUnit("pcs");
        c.setActive(true);
        c.setCurrentStock(stock);
        return c;
    }
}
