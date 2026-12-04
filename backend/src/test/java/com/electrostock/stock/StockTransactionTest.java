package com.electrostock.stock;

import com.electrostock.catalog.exception.BusinessRuleException;
import com.electrostock.catalog.model.Component;
import com.electrostock.catalog.repository.ComponentRepository;
import com.electrostock.stock.dto.StockIssueRequest;
import com.electrostock.stock.model.StockActor;
import com.electrostock.stock.model.StockMovement;
import com.electrostock.stock.model.StockRole;
import com.electrostock.stock.repository.StockMovementRepository;
import com.electrostock.stock.service.StockService;
import com.mongodb.MongoException;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@EnabledIfEnvironmentVariable(named = "STOCK_TEST_MONGODB_URI", matches = ".+")
@SpringBootTest(properties = {
    "spring.data.mongodb.uri=${STOCK_TEST_MONGODB_URI}",
    "spring.data.mongodb.auto-index-creation=true",
    "electrostock.mongodb.transactions.enabled=true"
})
class StockTransactionTest {
    private static final StockActor OPERATOR = new StockActor("stock-test", StockRole.STOREKEEPER);

    @Autowired StockService stockService;
    @Autowired ComponentRepository components;
    @Autowired MongoTemplate mongo;
    @MockitoSpyBean StockMovementRepository movements;

    private String componentId;

    @BeforeEach
    void insertComponent() {
        String partNumber = "stock-test-" + UUID.randomUUID();
        Component component = new Component();
        component.setPartNumber(partNumber);
        component.setPartNumberNormalized(partNumber);
        component.setName("Stock test component");
        component.setUnit("pcs");
        component.setActive(true);
        component.setCurrentStock(10);
        componentId = components.insert(component).getId();
    }

    @AfterEach
    void removeComponentAndMovements() {
        if (componentId != null) {
            mongo.remove(Query.query(Criteria.where("componentId").is(componentId)), StockMovement.class);
            components.deleteById(componentId);
        }
    }

    @Test
    void failedLedgerWriteRollsBackBalanceAndVersion() {
        Long startingVersion = components.findById(componentId).orElseThrow().getVersion();
        doThrow(new IllegalStateException("Simulated ledger failure")).when(movements).save(any(StockMovement.class));

        assertThatThrownBy(() -> stockService.recordIssue(issue(), OPERATOR))
            .isInstanceOf(IllegalStateException.class).hasMessage("Simulated ledger failure");

        Component component = components.findById(componentId).orElseThrow();
        assertThat(component.getCurrentStock()).isEqualTo(10);
        assertThat(component.getVersion()).isEqualTo(startingVersion);
        assertThat(stockService.listMovements(componentId, null, null, null, null)).isEmpty();
    }

    @Test
    void concurrentIssuesDoNotOversellOrDesynchronizeLedger() throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> tryIssue(ready, start));
            var second = workers.submit(() -> tryIssue(ready, start));
            try {
                assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            } finally {
                start.countDown();
            }
            assertThat(first.get(15, TimeUnit.SECONDS)).isNotEqualTo(second.get(15, TimeUnit.SECONDS));
        }

        assertThat(components.findById(componentId).orElseThrow().getCurrentStock()).isEqualTo(3);
        assertThat(stockService.listMovements(componentId, null, null, null, null)).singleElement()
            .satisfies(movement -> {
                assertThat(movement.balanceBefore()).isEqualTo(10);
                assertThat(movement.balanceAfter()).isEqualTo(3);
            });
    }

    private boolean tryIssue(CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        start.await();
        try {
            stockService.recordIssue(issue(), OPERATOR);
            return true;
        } catch (RuntimeException ex) {
            if (ex instanceof BusinessRuleException business && business.getStatus() == HttpStatus.CONFLICT) {
                return false;
            }
            for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
                if (cause instanceof MongoException mongoError
                    && mongoError.hasErrorLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL)) {
                    return false;
                }
            }
            throw ex;
        }
    }

    private StockIssueRequest issue() {
        return new StockIssueRequest(componentId, 7, null, null);
    }
}
