package com.electrostock.stock;

import com.electrostock.catalog.exception.BusinessRuleException;
import com.electrostock.catalog.exception.DuplicateResourceException;
import com.electrostock.catalog.model.Component;
import com.electrostock.catalog.repository.ComponentRepository;
import com.electrostock.stock.dto.BatchStockItemRequest;
import com.electrostock.stock.dto.BatchStockMovementRequest;
import com.electrostock.stock.dto.StockAdjustmentRequest;
import com.electrostock.stock.dto.StockIssueRequest;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StockConcurrencyTest {

    @Test
    void concurrentIssuesNeverDriveStockNegativeAndReconcileCleanly() throws Exception {
        InMemoryMongoStore store = new InMemoryMongoStore();
        store.putComponent(activeComponent("cmp-1", "RES-10K", 0));
        StockService stockService = store.createService();
        stockService.recordReceipt(
            new StockReceiptRequest("cmp-1", 25, "OPENING", "INIT-1", null, "Opening stock"),
            new StockActor("admin", StockRole.ADMIN)
        );

        int threadCount = 16;
        List<Throwable> errors = runConcurrently(threadCount, index ->
            stockService.recordIssue(
                new StockIssueRequest("cmp-1", 5, "WO-" + index, "Concurrent build"),
                new StockActor("worker-" + index, StockRole.STOREKEEPER)
            )
        );

        long failures = errors.stream().filter(BusinessRuleException.class::isInstance).count();
        assertThat(errors).hasSize(threadCount);
        assertThat(errors.stream().filter(java.util.Objects::isNull)).hasSize(5);
        assertThat(failures).isEqualTo(11);
        assertThat(store.getComponent("cmp-1").getCurrentStock()).isZero();

        StockReconciliationResponse reconciliation = stockService.reconcileComponent("cmp-1");
        assertThat(reconciliation.balanced()).isTrue();
        assertThat(reconciliation.currentStock()).isZero();
        assertThat(reconciliation.ledgerCalculatedStock()).isZero();
        assertThat(reconciliation.movementCount()).isEqualTo(6);
    }

    @Test
    void mixedConcurrentMovementsMaintainCausalLedgerSequenceAndBalance() throws Exception {
        InMemoryMongoStore store = new InMemoryMongoStore();
        store.putComponent(activeComponent("cmp-1", "CAP-100N", 0));
        StockService stockService = store.createService();
        stockService.recordReceipt(
            new StockReceiptRequest("cmp-1", 30, "OPENING", "INIT-2", null, "Opening stock"),
            new StockActor("admin", StockRole.ADMIN)
        );

        int threadCount = 24;
        List<Throwable> errors = runConcurrently(threadCount, index -> {
            int kind = index % 4;
            switch (kind) {
                case 0 -> stockService.recordReceipt(
                    new StockReceiptRequest("cmp-1", 10, "RECEIPT", "GRN-" + index, null, "Restock"),
                    new StockActor("proc", StockRole.PROCUREMENT_OFFICER)
                );
                case 1 -> stockService.recordIssue(
                    new StockIssueRequest("cmp-1", 4, "WO-" + index, "Issue"),
                    new StockActor("store", StockRole.STOREKEEPER)
                );
                case 2 -> stockService.recordReturn(
                    new StockReturnRequest("cmp-1", 2, "RET-" + index, "Lab return"),
                    new StockActor("store", StockRole.STOREKEEPER)
                );
                default -> stockService.recordAdjustment(
                    new StockAdjustmentRequest("cmp-1", -1, "AUD-" + index, "Cycle count"),
                    new StockActor("admin", StockRole.ADMIN)
                );
            }
        });

        assertThat(errors).allMatch(java.util.Objects::isNull);
        // 6 receipts (+60), 6 issues (-24), 6 returns (+12), 6 adjustments (-6) => net +42 from 30 = 72
        assertThat(store.getComponent("cmp-1").getCurrentStock()).isEqualTo(72);

        StockReconciliationResponse reconciliation = stockService.reconcileComponent("cmp-1");
        assertThat(reconciliation.balanced()).isTrue();
        assertThat(reconciliation.currentStock()).isEqualTo(72);
        assertThat(reconciliation.ledgerCalculatedStock()).isEqualTo(72);
        assertThat(reconciliation.movementCount()).isEqualTo(25);
    }

    @Test
    void concurrentDuplicateVerifiedGoodsReceiptsApplyStockExactlyOnce() throws Exception {
        InMemoryMongoStore store = new InMemoryMongoStore();
        store.putComponent(activeComponent("cmp-1", "MCU-ESP32", 0));
        StockService stockService = store.createTransactionalService();
        stockService.recordReceipt(
            new StockReceiptRequest("cmp-1", 10, "OPENING", "INIT-3", null, "Opening stock"),
            new StockActor("admin", StockRole.ADMIN)
        );

        int threadCount = 10;
        List<Throwable> errors = runConcurrently(threadCount, index ->
            stockService.recordVerifiedGoodsReceipt(
                "cmp-1",
                40,
                "GRN-RACE-001",
                "proc-" + index,
                StockRole.PROCUREMENT_OFFICER,
                "Verified delivery"
            )
        );

        long successes = errors.stream().filter(java.util.Objects::isNull).count();
        long duplicates = errors.stream().filter(DuplicateResourceException.class::isInstance).count();

        assertThat(successes).isEqualTo(1);
        assertThat(duplicates).isEqualTo(9);
        assertThat(store.getComponent("cmp-1").getCurrentStock()).isEqualTo(50);

        StockReconciliationResponse reconciliation = stockService.reconcileComponent("cmp-1");
        assertThat(reconciliation.balanced()).isTrue();
        assertThat(reconciliation.movementCount()).isEqualTo(2);
    }

    @Test
    void concurrentBatchIssuesRollBackCleanlyWhenSharedComponentDepletes() throws Exception {
        InMemoryMongoStore store = new InMemoryMongoStore();
        store.putComponent(activeComponent("cmp-1", "RES-10K", 0));
        store.putComponent(activeComponent("cmp-2", "REG-3V3", 0));
        StockService stockService = store.createTransactionalService();
        stockService.recordReceipt(
            new StockReceiptRequest("cmp-1", 15, "OPENING", "INIT-4A", null, "Opening stock"),
            new StockActor("admin", StockRole.ADMIN)
        );
        stockService.recordReceipt(
            new StockReceiptRequest("cmp-2", 9, "OPENING", "INIT-4B", null, "Opening stock"),
            new StockActor("admin", StockRole.ADMIN)
        );

        int threadCount = 8;
        List<Throwable> errors = runConcurrently(threadCount, index ->
            stockService.executeBatch(
                new BatchStockMovementRequest(
                    StockMovementType.ISSUE,
                    "WO-BATCH-" + index,
                    "Concurrent kit issue",
                    List.of(
                        new BatchStockItemRequest("cmp-1", 3),
                        new BatchStockItemRequest("cmp-2", 3)
                    )
                ),
                new StockActor("store-" + index, StockRole.STOREKEEPER)
            )
        );

        long successes = errors.stream().filter(java.util.Objects::isNull).count();
        long conflicts = errors.stream().filter(BusinessRuleException.class::isInstance).count();

        assertThat(successes).isEqualTo(3);
        assertThat(conflicts).isEqualTo(5);
        assertThat(store.getComponent("cmp-1").getCurrentStock()).isEqualTo(6);
        assertThat(store.getComponent("cmp-2").getCurrentStock()).isZero();

        assertThat(stockService.reconcileComponent("cmp-1").balanced()).isTrue();
        assertThat(stockService.reconcileComponent("cmp-2").balanced()).isTrue();
    }

    private static List<Throwable> runConcurrently(int threadCount, ThrowingIntConsumer task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Throwable>> futures = new ArrayList<>(threadCount);

        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            Callable<Throwable> callable = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    task.accept(idx);
                    return null;
                } catch (Throwable ex) {
                    return ex;
                }
            };
            futures.add(pool.submit(callable));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        List<Throwable> results = new ArrayList<>(threadCount);
        for (Future<Throwable> future : futures) {
            results.add(future.get(10, TimeUnit.SECONDS));
        }
        pool.shutdownNow();
        return results;
    }

    @FunctionalInterface
    private interface ThrowingIntConsumer {
        void accept(int index) throws Exception;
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

    /**
     * Thread-safe in-memory MongoDB behavioral double implementing atomic findAndModify
     * predicates, unique sparse idempotency keys, and compensating updates.
     */
    private static final class InMemoryMongoStore {

        private final Map<String, Component> components = new HashMap<>();
        private final Map<String, StockMovement> movements = new HashMap<>();
        private final Set<String> idempotencyKeys = new HashSet<>();
        private final AtomicInteger idSeq = new AtomicInteger();
        private final ReentrantLock txLock = new ReentrantLock();

        synchronized void putComponent(Component component) {
            components.put(component.getId(), copyComponent(component));
        }

        synchronized Component getComponent(String id) {
            return copyComponent(components.get(id));
        }

        synchronized Optional<Component> findComponent(String id) {
            Component found = components.get(id);
            return found != null ? Optional.of(copyComponent(found)) : Optional.empty();
        }

        synchronized Component findAndModify(Query query, Update update) {
            Document qDoc = query.getQueryObject();
            String id = qDoc.getString("_id");
            Component comp = components.get(id);
            if (comp == null) {
                return null;
            }
            if (Boolean.TRUE.equals(qDoc.get("active")) && !comp.isActive()) {
                return null;
            }
            Document incDoc = update.getUpdateObject().get("$inc", Document.class);
            int delta = incDoc.getInteger("currentStock", 0);
            long seqDelta = incDoc.get("ledgerSequence") instanceof Number n ? n.longValue() : 0L;

            if (delta < 0 && comp.getCurrentStock() < Math.abs(delta)) {
                return null;
            }
            comp.setCurrentStock(comp.getCurrentStock() + delta);
            comp.setLedgerSequence(comp.getLedgerSequence() + seqDelta);
            return copyComponent(comp);
        }

        synchronized void updateFirst(Query query, Update update) {
            String id = query.getQueryObject().getString("_id");
            Component comp = components.get(id);
            if (comp == null) {
                return;
            }
            Document incDoc = update.getUpdateObject().get("$inc", Document.class);
            if (incDoc != null) {
                comp.setCurrentStock(comp.getCurrentStock() + incDoc.getInteger("currentStock", 0));
            }
        }

        synchronized boolean existsByIdempotencyKey(String key) {
            return idempotencyKeys.contains(key);
        }

        synchronized StockMovement saveMovement(StockMovement movement) {
            if (movement.getIdempotencyKey() != null && !idempotencyKeys.add(movement.getIdempotencyKey())) {
                throw new DuplicateKeyException("Duplicate idempotencyKey: " + movement.getIdempotencyKey());
            }
            if (movement.getId() == null) {
                movement.setId("mov-" + idSeq.incrementAndGet());
            }
            movements.put(movement.getId(), movement);
            return movement;
        }

        synchronized void deleteMovement(String id) {
            StockMovement removed = movements.remove(id);
            if (removed != null && removed.getIdempotencyKey() != null) {
                idempotencyKeys.remove(removed.getIdempotencyKey());
            }
        }

        synchronized List<StockMovement> findMovementsByComponent(String componentId) {
            return movements.values().stream()
                .filter(m -> componentId.equals(m.getComponentId()))
                .sorted(Comparator.comparing(StockMovement::getOccurredAt))
                .toList();
        }

        StockService createService() {
            return createService(null);
        }

        StockService createTransactionalService() {
            PlatformTransactionManager txManager = new PlatformTransactionManager() {
                private final ThreadLocal<Snapshot> snapshotHolder = new ThreadLocal<>();

                @Override
                public TransactionStatus getTransaction(TransactionDefinition definition) {
                    txLock.lock();
                    snapshotHolder.set(takeSnapshot());
                    return new SimpleTransactionStatus();
                }

                @Override
                public void commit(TransactionStatus status) {
                    try {
                        snapshotHolder.remove();
                    } finally {
                        txLock.unlock();
                    }
                }

                @Override
                public void rollback(TransactionStatus status) {
                    try {
                        Snapshot snapshot = snapshotHolder.get();
                        if (snapshot != null) {
                            restoreSnapshot(snapshot);
                        }
                        snapshotHolder.remove();
                    } finally {
                        txLock.unlock();
                    }
                }
            };
            return createService(new TransactionTemplate(txManager));
        }

        private synchronized Snapshot takeSnapshot() {
            Map<String, Component> compCopy = new HashMap<>();
            components.forEach((k, v) -> compCopy.put(k, copyComponent(v)));
            return new Snapshot(compCopy, new HashMap<>(movements), new HashSet<>(idempotencyKeys));
        }

        private synchronized void restoreSnapshot(Snapshot snapshot) {
            components.clear();
            components.putAll(snapshot.components());
            movements.clear();
            movements.putAll(snapshot.movements());
            idempotencyKeys.clear();
            idempotencyKeys.addAll(snapshot.idempotencyKeys());
        }

        private record Snapshot(
            Map<String, Component> components,
            Map<String, StockMovement> movements,
            Set<String> idempotencyKeys
        ) {
        }

        private StockService createService(TransactionTemplate transactionTemplate) {
            ComponentRepository componentRepo = mock(ComponentRepository.class);
            when(componentRepo.findById(any())).thenAnswer(inv -> findComponent(inv.getArgument(0)));

            StockMovementRepository movementRepo = mock(StockMovementRepository.class);
            when(movementRepo.existsByIdempotencyKey(any())).thenAnswer(inv -> existsByIdempotencyKey(inv.getArgument(0)));
            when(movementRepo.save(any(StockMovement.class))).thenAnswer(inv -> saveMovement(inv.getArgument(0)));
            doAnswer(inv -> {
                deleteMovement(inv.getArgument(0));
                return null;
            }).when(movementRepo).deleteById(any());
            when(movementRepo.findByComponentIdOrderByOccurredAtAsc(any()))
                .thenAnswer(inv -> findMovementsByComponent(inv.getArgument(0)));

            MongoTemplate mongoTemplate = mock(MongoTemplate.class);
            when(mongoTemplate.findAndModify(
                any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Component.class)
            )).thenAnswer(inv -> findAndModify(inv.getArgument(0), inv.getArgument(1)));
            when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(Component.class)))
                .thenAnswer(inv -> {
                    updateFirst(inv.getArgument(0), inv.getArgument(1));
                    return null;
                });

            return new StockService(
                componentRepo,
                movementRepo,
                mongoTemplate,
                new StockAuthorizationService(),
                transactionTemplate
            );
        }

        private static Component copyComponent(Component source) {
            if (source == null) {
                return null;
            }
            Component copy = new Component();
            copy.setId(source.getId());
            copy.setPartNumber(source.getPartNumber());
            copy.setName(source.getName());
            copy.setUnit(source.getUnit());
            copy.setActive(source.isActive());
            copy.setCurrentStock(source.getCurrentStock());
            copy.setLedgerSequence(source.getLedgerSequence());
            return copy;
        }
    }
}
