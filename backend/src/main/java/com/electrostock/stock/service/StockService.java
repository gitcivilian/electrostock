package com.electrostock.stock.service;

import com.electrostock.catalog.exception.BusinessRuleException;
import com.electrostock.catalog.exception.DuplicateResourceException;
import com.electrostock.catalog.exception.ResourceNotFoundException;
import com.electrostock.catalog.model.Component;
import com.electrostock.catalog.repository.ComponentRepository;
import com.electrostock.catalog.service.CatalogQueryHelper;
import com.electrostock.stock.dto.BatchStockItemRequest;
import com.electrostock.stock.dto.BatchStockMovementRequest;
import com.electrostock.stock.dto.StockAdjustmentRequest;
import com.electrostock.stock.dto.StockIssueRequest;
import com.electrostock.stock.dto.StockMovementCommand;
import com.electrostock.stock.dto.StockMovementResponse;
import com.electrostock.stock.dto.StockReceiptRequest;
import com.electrostock.stock.dto.StockReconciliationResponse;
import com.electrostock.stock.dto.StockReturnRequest;
import com.electrostock.stock.model.StockActor;
import com.electrostock.stock.model.StockMovement;
import com.electrostock.stock.model.StockMovementType;
import com.electrostock.stock.model.StockRole;
import com.electrostock.stock.repository.StockMovementRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class StockService {

    private final ComponentRepository componentRepository;
    private final StockMovementRepository stockMovementRepository;
    private final MongoTemplate mongoTemplate;
    private final StockAuthorizationService authorizationService;
    private final TransactionTemplate transactionTemplate;

    public StockService(
        ComponentRepository componentRepository,
        StockMovementRepository stockMovementRepository,
        MongoTemplate mongoTemplate,
        StockAuthorizationService authorizationService
    ) {
        this(componentRepository, stockMovementRepository, mongoTemplate, authorizationService, (TransactionTemplate) null);
    }

    @Autowired
    public StockService(
        ComponentRepository componentRepository,
        StockMovementRepository stockMovementRepository,
        MongoTemplate mongoTemplate,
        StockAuthorizationService authorizationService,
        ObjectProvider<PlatformTransactionManager> transactionManagerProvider
    ) {
        this(
            componentRepository,
            stockMovementRepository,
            mongoTemplate,
            authorizationService,
            toTemplate(transactionManagerProvider != null ? transactionManagerProvider.getIfAvailable() : null)
        );
    }

    public StockService(
        ComponentRepository componentRepository,
        StockMovementRepository stockMovementRepository,
        MongoTemplate mongoTemplate,
        StockAuthorizationService authorizationService,
        TransactionTemplate transactionTemplate
    ) {
        this.componentRepository = componentRepository;
        this.stockMovementRepository = stockMovementRepository;
        this.mongoTemplate = mongoTemplate;
        this.authorizationService = authorizationService;
        this.transactionTemplate = transactionTemplate;
    }

    private static TransactionTemplate toTemplate(PlatformTransactionManager transactionManager) {
        return transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    public StockMovementResponse recordReceipt(StockReceiptRequest request, StockActor actor) {
        String referenceType = CatalogQueryHelper.trimToNull(request.referenceType());
        return executeMovement(new StockMovementCommand(
            request.componentId(),
            StockMovementType.RECEIPT,
            request.quantity(),
            referenceType != null ? referenceType : "RECEIPT",
            request.referenceNumber(),
            request.idempotencyKey(),
            request.reason(),
            actor != null ? actor.userId() : null,
            actor != null ? actor.role() : null
        ));
    }

    /**
     * Reusable entry point for Member 3's verified goods receipts so each
     * verified delivery line updates inventory exactly once.
     */
    public StockMovementResponse recordVerifiedGoodsReceipt(
        String componentId,
        int quantity,
        String deliveryReference,
        String performedBy,
        StockRole role,
        String notes
    ) {
        String normalizedRef = CatalogQueryHelper.trimToNull(deliveryReference);
        if (normalizedRef == null) {
            throw new BusinessRuleException(
                HttpStatus.BAD_REQUEST,
                "Delivery reference is required for verified goods receipts."
            );
        }
        String normalizedComponentId = CatalogQueryHelper.trimToNull(componentId);
        if (normalizedComponentId == null) {
            throw new BusinessRuleException(HttpStatus.BAD_REQUEST, "Component ID is required.");
        }
        String idempotencyKey = "GOODS_RECEIPT:" + normalizedRef + ":" + normalizedComponentId;
        return executeMovement(new StockMovementCommand(
            normalizedComponentId,
            StockMovementType.RECEIPT,
            quantity,
            "GOODS_RECEIPT",
            normalizedRef,
            idempotencyKey,
            notes,
            performedBy,
            role != null ? role : StockRole.PROCUREMENT_OFFICER
        ));
    }

    public StockMovementResponse recordIssue(StockIssueRequest request, StockActor actor) {
        return executeMovement(new StockMovementCommand(
            request.componentId(),
            StockMovementType.ISSUE,
            -request.quantity(),
            "ISSUE",
            request.referenceNumber(),
            null,
            request.reason(),
            actor != null ? actor.userId() : null,
            actor != null ? actor.role() : null
        ));
    }

    public StockMovementResponse recordReturn(StockReturnRequest request, StockActor actor) {
        return executeMovement(new StockMovementCommand(
            request.componentId(),
            StockMovementType.RETURN,
            request.quantity(),
            "RETURN",
            request.referenceNumber(),
            null,
            request.reason(),
            actor != null ? actor.userId() : null,
            actor != null ? actor.role() : null
        ));
    }

    public StockMovementResponse recordAdjustment(StockAdjustmentRequest request, StockActor actor) {
        return executeMovement(new StockMovementCommand(
            request.componentId(),
            StockMovementType.ADJUSTMENT,
            request.quantityDelta(),
            "ADJUSTMENT",
            request.referenceNumber(),
            null,
            request.reason(),
            actor != null ? actor.userId() : null,
            actor != null ? actor.role() : null
        ));
    }

    /**
     * Executes a multi-component stock movement (RECEIPT, ISSUE, or RETURN) inside a
     * single atomic transaction so either every line updates or none do.
     */
    public List<StockMovementResponse> executeBatch(BatchStockMovementRequest request, StockActor actor) {
        if (request == null || request.movementType() == null) {
            throw new BusinessRuleException(HttpStatus.BAD_REQUEST, "Batch movement type is required.");
        }
        if (request.movementType() == StockMovementType.ADJUSTMENT) {
            throw new BusinessRuleException(
                HttpStatus.BAD_REQUEST,
                "Batch movements support RECEIPT, ISSUE, and RETURN only."
            );
        }

        StockRole effectiveRole = authorizationService.authorize(
            request.movementType(),
            actor != null ? actor.role() : null
        );
        String reason = CatalogQueryHelper.trimToNull(request.reason());
        if (request.movementType() == StockMovementType.RETURN && reason == null) {
            throw new BusinessRuleException(HttpStatus.BAD_REQUEST, "A reason is required for RETURN movements.");
        }

        Set<String> seenComponents = new HashSet<>();
        for (BatchStockItemRequest item : request.items()) {
            String cid = CatalogQueryHelper.trimToNull(item.componentId());
            if (cid == null || !seenComponents.add(cid)) {
                throw new BusinessRuleException(
                    HttpStatus.BAD_REQUEST,
                    "Each batch line must reference a unique component ID."
                );
            }
        }

        String actorId = actor != null ? actor.userId() : null;
        String referenceNumber = CatalogQueryHelper.trimToNull(request.referenceNumber());

        return executeAtomically(() -> {
            List<StockMovementResponse> recorded = new ArrayList<>(request.items().size());
            try {
                for (BatchStockItemRequest item : request.items()) {
                    int signedDelta = request.movementType() == StockMovementType.ISSUE
                        ? -item.quantity()
                        : item.quantity();
                    recorded.add(applySingleMovement(new StockMovementCommand(
                        item.componentId(),
                        request.movementType(),
                        signedDelta,
                        request.movementType().name(),
                        referenceNumber,
                        null,
                        reason,
                        actorId,
                        effectiveRole
                    ), effectiveRole));
                }
                return List.copyOf(recorded);
            } catch (RuntimeException ex) {
                if (transactionTemplate == null) {
                    compensateBatch(recorded);
                }
                throw ex;
            }
        });
    }

    public StockMovementResponse executeMovement(StockMovementCommand command) {
        if (command == null || command.movementType() == null) {
            throw new BusinessRuleException(HttpStatus.BAD_REQUEST, "Stock movement command and type are required.");
        }

        StockRole effectiveRole = authorizationService.authorize(command.movementType(), command.performedByRole());
        return executeAtomically(() -> applySingleMovement(command, effectiveRole));
    }

    public StockReconciliationResponse reconcileComponent(String componentId) {
        String normalizedId = CatalogQueryHelper.trimToNull(componentId);
        if (normalizedId == null) {
            throw new BusinessRuleException(HttpStatus.BAD_REQUEST, "Component ID is required.");
        }
        Component component = componentRepository.findById(normalizedId)
            .orElseThrow(() -> new ResourceNotFoundException("Component not found: " + normalizedId));

        List<StockMovement> movements = stockMovementRepository.findByComponentIdOrderByOccurredAtAsc(normalizedId)
            .stream()
            .sorted((a, b) -> {
                if (a.getSequenceNumber() > 0 && b.getSequenceNumber() > 0) {
                    return Long.compare(a.getSequenceNumber(), b.getSequenceNumber());
                }
                if (a.getOccurredAt() != null && b.getOccurredAt() != null) {
                    return a.getOccurredAt().compareTo(b.getOccurredAt());
                }
                return 0;
            })
            .toList();
        int runningStock = 0;
        boolean chainConsistent = true;
        Instant lastOccurredAt = null;

        for (StockMovement movement : movements) {
            if (movement.getBalanceBefore() != runningStock
                || movement.getBalanceAfter() != runningStock + movement.getQuantityDelta()) {
                chainConsistent = false;
            }
            runningStock += movement.getQuantityDelta();
            lastOccurredAt = movement.getOccurredAt();
        }

        boolean balanced = chainConsistent && component.getCurrentStock() == runningStock;
        return new StockReconciliationResponse(
            component.getId(),
            component.getPartNumber(),
            component.getName(),
            component.getUnit() != null ? component.getUnit() : "pcs",
            component.getCurrentStock(),
            runningStock,
            movements.size(),
            balanced,
            lastOccurredAt
        );
    }

    private StockMovementResponse applySingleMovement(StockMovementCommand command, StockRole effectiveRole) {
        String componentId = CatalogQueryHelper.trimToNull(command.componentId());
        if (componentId == null) {
            throw new BusinessRuleException(HttpStatus.BAD_REQUEST, "Component ID is required.");
        }

        validateQuantityDelta(command.movementType(), command.quantityDelta());

        String reason = CatalogQueryHelper.trimToNull(command.reason());
        if ((command.movementType() == StockMovementType.ADJUSTMENT
            || command.movementType() == StockMovementType.RETURN) && reason == null) {
            throw new BusinessRuleException(
                HttpStatus.BAD_REQUEST,
                "A reason is required for " + command.movementType() + " movements."
            );
        }

        String idempotencyKey = CatalogQueryHelper.trimToNull(command.idempotencyKey());
        if (idempotencyKey != null && stockMovementRepository.existsByIdempotencyKey(idempotencyKey)) {
            throw new DuplicateResourceException(
                "Duplicate stock movement rejected for reference key '" + idempotencyKey + "'."
            );
        }

        Component existing = componentRepository.findById(componentId)
            .orElseThrow(() -> new ResourceNotFoundException("Component not found: " + componentId));
        if (!existing.isActive()) {
            throw new BusinessRuleException(
                HttpStatus.CONFLICT,
                "Component '" + existing.getPartNumber() + "' is inactive. Reactivate it before recording stock movements."
            );
        }

        int delta = command.quantityDelta();
        Instant now = Instant.now();
        Query atomicQuery = buildAtomicBalanceQuery(componentId, delta);
        Update atomicUpdate = new Update()
            .inc("currentStock", delta)
            .inc("ledgerSequence", 1L)
            .inc("version", 1L)
            .set("updatedAt", now);

        Component updated = mongoTemplate.findAndModify(
            atomicQuery,
            atomicUpdate,
            FindAndModifyOptions.options().returnNew(true),
            Component.class
        );

        if (updated == null) {
            throw resolveUpdateFailure(componentId, delta);
        }

        int balanceAfter = updated.getCurrentStock();
        int balanceBefore = balanceAfter - delta;

        StockMovement movement = new StockMovement();
        movement.setComponentId(updated.getId());
        movement.setPartNumber(updated.getPartNumber());
        movement.setComponentName(updated.getName());
        movement.setUnit(updated.getUnit());
        movement.setMovementType(command.movementType());
        movement.setQuantityDelta(delta);
        movement.setQuantity(Math.abs(delta));
        movement.setBalanceBefore(balanceBefore);
        movement.setBalanceAfter(balanceAfter);
        movement.setSequenceNumber(updated.getLedgerSequence());
        movement.setReferenceType(CatalogQueryHelper.trimToNull(command.referenceType()));
        movement.setReferenceNumber(CatalogQueryHelper.trimToNull(command.referenceNumber()));
        movement.setIdempotencyKey(idempotencyKey);
        movement.setReason(reason);
        String performedBy = CatalogQueryHelper.trimToNull(command.performedBy());
        movement.setPerformedBy(performedBy != null ? performedBy : "system");
        movement.setPerformedByRole(effectiveRole.name());
        movement.setOccurredAt(now);

        try {
            StockMovement saved = stockMovementRepository.save(movement);
            return toResponse(saved);
        } catch (DuplicateKeyException ex) {
            throw new DuplicateResourceException(
                "Duplicate stock movement rejected for reference key '" + idempotencyKey + "'."
            );
        }
    }

    private <T> T executeAtomically(Supplier<T> action) {
        if (transactionTemplate == null) {
            return action.get();
        }
        return transactionTemplate.execute(status -> action.get());
    }

    private void compensateBatch(List<StockMovementResponse> appliedMovements) {
        for (int i = appliedMovements.size() - 1; i >= 0; i--) {
            StockMovementResponse entry = appliedMovements.get(i);
            mongoTemplate.updateFirst(
                Query.query(Criteria.where("_id").is(entry.componentId())),
                new Update().inc("currentStock", -entry.quantityDelta()),
                Component.class
            );
            if (entry.id() != null) {
                stockMovementRepository.deleteById(entry.id());
            }
        }
    }

    public List<StockMovementResponse> listMovements(
        String componentId,
        String movementTypeParam,
        String search,
        Instant from,
        Instant to
    ) {
        return listMovements(componentId, movementTypeParam, null, search, from, to);
    }

    public List<StockMovementResponse> listMovements(
        String componentId,
        String movementTypeParam,
        String performedBy,
        String search,
        Instant from,
        Instant to
    ) {
        StockMovementType movementType = StockMovementType.fromParam(movementTypeParam);
        List<Criteria> criteriaList = new ArrayList<>();

        String normalizedComponentId = CatalogQueryHelper.trimToNull(componentId);
        if (normalizedComponentId != null) {
            criteriaList.add(Criteria.where("componentId").is(normalizedComponentId));
        }

        if (movementType != null) {
            criteriaList.add(Criteria.where("movementType").is(movementType));
        }

        String normalizedUser = CatalogQueryHelper.trimToNull(performedBy);
        if (normalizedUser != null) {
            criteriaList.add(Criteria.where("performedBy").regex(Pattern.quote(normalizedUser), "i"));
        }

        if (from != null && to != null) {
            if (from.isAfter(to)) {
                throw new BusinessRuleException(HttpStatus.BAD_REQUEST, "'from' timestamp must not be after 'to'.");
            }
            criteriaList.add(Criteria.where("occurredAt").gte(from).lte(to));
        } else if (from != null) {
            criteriaList.add(Criteria.where("occurredAt").gte(from));
        } else if (to != null) {
            criteriaList.add(Criteria.where("occurredAt").lte(to));
        }

        String normalizedSearch = CatalogQueryHelper.trimToNull(search);
        if (normalizedSearch != null) {
            String escaped = Pattern.quote(normalizedSearch);
            criteriaList.add(new Criteria().orOperator(
                Criteria.where("partNumber").regex(escaped, "i"),
                Criteria.where("componentName").regex(escaped, "i"),
                Criteria.where("referenceNumber").regex(escaped, "i"),
                Criteria.where("reason").regex(escaped, "i"),
                Criteria.where("performedBy").regex(escaped, "i")
            ));
        }

        Query query = new Query();
        if (!criteriaList.isEmpty()) {
            query.addCriteria(new Criteria().andOperator(criteriaList));
        }
        query.with(Sort.by(Sort.Direction.DESC, "occurredAt"));

        return mongoTemplate.find(query, StockMovement.class).stream()
            .map(StockService::toResponse)
            .toList();
    }

    public StockMovementResponse getMovementById(String id) {
        StockMovement movement = stockMovementRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Stock movement not found: " + id));
        return toResponse(movement);
    }

    private static Query buildAtomicBalanceQuery(String componentId, int delta) {
        Criteria criteria = Criteria.where("_id").is(componentId).and("active").is(true);
        if (delta < 0) {
            criteria = criteria.and("currentStock").gte(Math.abs(delta));
        } else {
            criteria = criteria.andOperator(new Criteria().orOperator(
                Criteria.where("currentStock").exists(false),
                Criteria.where("currentStock").lte(Integer.MAX_VALUE - delta)
            ));
        }
        return Query.query(criteria);
    }

    private RuntimeException resolveUpdateFailure(String componentId, int delta) {
        Component latest = componentRepository.findById(componentId)
            .orElseThrow(() -> new ResourceNotFoundException("Component not found: " + componentId));
        if (!latest.isActive()) {
            return new BusinessRuleException(
                HttpStatus.CONFLICT,
                "Component '" + latest.getPartNumber() + "' is inactive. Reactivate it before recording stock movements."
            );
        }
        if (delta > 0) {
            return new BusinessRuleException(HttpStatus.CONFLICT, "Movement would exceed the supported stock balance.");
        }
        String unit = latest.getUnit() != null ? latest.getUnit() : "pcs";
        return new BusinessRuleException(
            HttpStatus.CONFLICT,
            "Insufficient stock for '" + latest.getPartNumber() + "': available "
                + latest.getCurrentStock() + " " + unit
                + ", requested reduction " + Math.abs(delta) + " " + unit + "."
        );
    }

    private static void validateQuantityDelta(StockMovementType movementType, int delta) {
        if (delta == Integer.MIN_VALUE) {
            throw new BusinessRuleException(HttpStatus.BAD_REQUEST, "Stock quantity change is out of range.");
        }
        switch (movementType) {
            case RECEIPT, RETURN -> {
                if (delta <= 0) {
                    throw new BusinessRuleException(
                        HttpStatus.BAD_REQUEST,
                        movementType + " quantity must be greater than zero."
                    );
                }
            }
            case ISSUE -> {
                if (delta >= 0) {
                    throw new BusinessRuleException(
                        HttpStatus.BAD_REQUEST,
                        "ISSUE movement delta must be negative."
                    );
                }
            }
            case ADJUSTMENT -> {
                if (delta == 0) {
                    throw new BusinessRuleException(
                        HttpStatus.BAD_REQUEST,
                        "Adjustment quantity delta must be non-zero."
                    );
                }
            }
        }
    }

    private static StockMovementResponse toResponse(StockMovement movement) {
        return new StockMovementResponse(
            movement.getId(),
            movement.getComponentId(),
            movement.getPartNumber(),
            movement.getComponentName(),
            movement.getUnit(),
            movement.getMovementType(),
            movement.getQuantityDelta(),
            movement.getQuantity(),
            movement.getBalanceBefore(),
            movement.getBalanceAfter(),
            movement.getReferenceType(),
            movement.getReferenceNumber(),
            movement.getIdempotencyKey(),
            movement.getReason(),
            movement.getPerformedBy(),
            movement.getPerformedByRole(),
            movement.getOccurredAt()
        );
    }
}
