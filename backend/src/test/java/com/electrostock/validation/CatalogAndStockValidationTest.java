package com.electrostock.validation;

import com.electrostock.catalog.dto.CategoryRequest;
import com.electrostock.catalog.dto.ComponentRequest;
import com.electrostock.catalog.exception.BusinessRuleException;
import com.electrostock.catalog.exception.ForbiddenOperationException;
import com.electrostock.catalog.model.Category;
import com.electrostock.catalog.model.RecordStatus;
import com.electrostock.catalog.repository.CategoryRepository;
import com.electrostock.catalog.repository.ComponentRepository;
import com.electrostock.catalog.service.ComponentService;
import com.electrostock.stock.dto.BatchStockItemRequest;
import com.electrostock.stock.dto.BatchStockMovementRequest;
import com.electrostock.stock.dto.StockAdjustmentRequest;
import com.electrostock.stock.dto.StockIssueRequest;
import com.electrostock.stock.dto.StockReceiptRequest;
import com.electrostock.stock.dto.StockReturnRequest;
import com.electrostock.stock.model.StockMovementType;
import com.electrostock.stock.model.StockRole;
import com.electrostock.stock.repository.StockMovementRepository;
import com.electrostock.stock.service.StockAuthorizationService;
import com.electrostock.stock.service.StockService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogAndStockValidationTest {

    private static Validator validator;

    @Mock
    private ComponentRepository componentRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private StockMovementRepository stockMovementRepository;

    @Mock
    private MongoTemplate mongoTemplate;

    @BeforeAll
    static void initValidator() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Test
    void rejectsInvalidCategoryAndComponentBeanConstraints() {
        CategoryRequest badCategory = new CategoryRequest("bad code!", " ", "x".repeat(301));
        Set<ConstraintViolation<CategoryRequest>> catViolations = validator.validate(badCategory);
        assertThat(catViolations).hasSize(3);

        ComponentRequest badComponent = new ComponentRequest(
            "bad part!", "", "", null, null, "", "", -1, null, null
        );
        Set<ConstraintViolation<ComponentRequest>> cmpViolations = validator.validate(badComponent);
        assertThat(cmpViolations).extracting(ConstraintViolation::getMessage)
            .contains(
                "Part number may contain only letters, numbers, dots, slashes, hyphens, and underscores",
                "Component name is required",
                "Category is required",
                "Unit of measure is required",
                "Storage location is required",
                "Reorder threshold cannot be negative"
            );
    }

    @Test
    void rejectsInvalidStockMovementRequests() {
        assertThat(validator.validate(new StockReceiptRequest("cmp-1", 0, null, null, null, null)))
            .extracting(ConstraintViolation::getMessage)
            .contains("Receipt quantity must be at least 1");

        assertThat(validator.validate(new StockIssueRequest("cmp-1", 1_000_001, null, null)))
            .extracting(ConstraintViolation::getMessage)
            .contains("Issue quantity must be 1,000,000 or less");

        assertThat(validator.validate(new StockReturnRequest("cmp-1", 2, null, "   ")))
            .extracting(ConstraintViolation::getMessage)
            .contains("Return reason is required");

        assertThat(validator.validate(new StockAdjustmentRequest("cmp-1", null, null, "")))
            .extracting(ConstraintViolation::getMessage)
            .contains("Adjustment quantity delta is required", "Adjustment reason is required for audit compliance");

        BatchStockMovementRequest badBatch = new BatchStockMovementRequest(
            StockMovementType.ISSUE,
            "WO-1",
            null,
            List.of(new BatchStockItemRequest("", 0))
        );
        assertThat(validator.validate(badBatch))
            .extracting(ConstraintViolation::getMessage)
            .contains("Component ID is required for every batch line", "Quantity must be at least 1");
    }

    @Test
    void rejectsIncompleteOrOversizedComponentSpecifications() {
        ComponentService componentService = new ComponentService(
            componentRepository,
            categoryRepository,
            mongoTemplate
        );
        Category active = new Category();
        active.setId("cat-1");
        active.setCode("RES");
        active.setName("Resistors");
        active.setActive(true);

        when(componentRepository.existsByPartNumberNormalized("RES-10K")).thenReturn(false);
        when(categoryRepository.findById("cat-1")).thenReturn(Optional.of(active));

        Map<String, String> incomplete = new LinkedHashMap<>();
        incomplete.put("Resistance", "   ");
        assertThatThrownBy(() -> componentService.create(
            new ComponentRequest("RES-10K", "10k", "cat-1", null, null, "pcs", "Bin 1", 5, incomplete, null)
        ))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("both a name and a value");

        Map<String, String> tooMany = new LinkedHashMap<>();
        for (int i = 1; i <= 26; i++) {
            tooMany.put("Spec" + i, "Val" + i);
        }
        assertThatThrownBy(() -> componentService.create(
            new ComponentRequest("RES-10K", "10k", "cat-1", null, null, "pcs", "Bin 1", 5, tooMany, null)
        ))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("At most 25");
    }

    @Test
    void rejectsInvalidQueryEnumsDateRangesAndDeliveryReferences() {
        assertThatThrownBy(() -> RecordStatus.fromParam("ARCHIVED"))
            .isInstanceOf(BusinessRuleException.class)
            .satisfies(ex -> assertThat(((BusinessRuleException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> StockMovementType.fromParam("TRANSFER"))
            .isInstanceOf(BusinessRuleException.class)
            .satisfies(ex -> assertThat(((BusinessRuleException) ex).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> StockRole.fromValue("GUEST"))
            .isInstanceOf(ForbiddenOperationException.class);

        StockService stockService = new StockService(
            componentRepository,
            stockMovementRepository,
            mongoTemplate,
            new StockAuthorizationService()
        );

        assertThatThrownBy(() -> stockService.listMovements(
            null,
            null,
            null,
            null,
            Instant.parse("2026-12-05T00:00:00Z"),
            Instant.parse("2026-12-01T00:00:00Z")
        ))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("'from' timestamp must not be after 'to'");

        assertThatThrownBy(() -> stockService.recordVerifiedGoodsReceipt(
            "cmp-1", 10, "   ", "proc-1", StockRole.PROCUREMENT_OFFICER, null
        ))
            .isInstanceOf(BusinessRuleException.class)
            .hasMessageContaining("Delivery reference is required");
    }
}
