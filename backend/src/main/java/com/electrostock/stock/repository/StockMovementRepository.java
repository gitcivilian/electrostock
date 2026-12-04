package com.electrostock.stock.repository;

import com.electrostock.stock.model.StockMovement;
import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface StockMovementRepository extends MongoRepository<StockMovement, String> {

    Optional<StockMovement> findByIdempotencyKey(String idempotencyKey);

    boolean existsByIdempotencyKey(String idempotencyKey);

    List<StockMovement> findByComponentIdOrderByOccurredAtAsc(String componentId);
}
