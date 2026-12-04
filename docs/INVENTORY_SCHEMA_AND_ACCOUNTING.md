# Inventory Schema & Stock-Accounting Rules

This document describes ElectroStock's inventory and stock-ledger MongoDB schema, integrity constraints, stock-accounting rules, role authorization matrix, concurrency ordering, idempotency guarantees, and transaction/rollback behavior.

---

## 1. Persistence Architecture

ElectroStock uses **Spring Data MongoDB** (`spring.data.mongodb.auto-index-creation: true`) with three collections owned by Member 2:

1. `categories` (`Category`) — Master catalog grouping for electronic components.
2. `components` (`Component`) — Component master data, technical specifications, storage locations, reorder thresholds, current stock balance, and monotonic ledger sequence.
3. `stock_movements` (`StockMovement`) — Append-only, immutable transaction ledger recording every stock change, before/after balances, sequence order, actor attribution, and optional idempotency keys.

```mermaid
erDiagram
    CATEGORIES ||--o{ COMPONENTS : categorizes
    COMPONENTS ||--o{ STOCK_MOVEMENTS : tracks

    CATEGORIES {
        string id PK "_id"
        string code UK "Unique, normalized UPPERCASE"
        string name
        string nameNormalized UK "Unique, normalized lowercase"
        string description
        boolean active "Indexed"
        instant createdAt
        instant updatedAt
    }

    COMPONENTS {
        string id PK "_id"
        string partNumber
        string partNumberNormalized UK "Unique, normalized UPPERCASE"
        string name
        string categoryId FK "Indexed -> categories._id"
        string manufacturer
        string packageType
        string unit
        string storageLocation "Indexed"
        int reorderThreshold "Must be >= 0"
        int currentStock "Non-negative invariant (>= 0)"
        long ledgerSequence "Monotonic atomic counter"
        long version "Optimistic @Version"
        map specifications "Up to 25 key-value pairs"
        string specificationsText "Flattened searchable string"
        string description
        boolean active "Indexed"
        instant createdAt
        instant updatedAt
    }

    STOCK_MOVEMENTS {
        string id PK "_id"
        string componentId FK "Indexed -> components._id"
        string partNumber "Point-in-time snapshot"
        string componentName "Point-in-time snapshot"
        string unit "Point-in-time snapshot"
        string movementType "RECEIPT | ISSUE | RETURN | ADJUSTMENT (Indexed)"
        int quantityDelta "Signed change (+/-)"
        int quantity "Absolute magnitude (> 0)"
        int balanceBefore
        int balanceAfter "balanceBefore + quantityDelta"
        long sequenceNumber "Causal order from ledgerSequence"
        string referenceType
        string referenceNumber "Indexed"
        string idempotencyKey UK "Unique + sparse index"
        string reason
        string performedBy
        string performedByRole
        instant occurredAt "Indexed"
    }
```

> [!NOTE]
> The initial milestone plan in [PROJECT_PLAN.md](PROJECT_PLAN.md) outlined relational PostgreSQL tables; the implemented backend preserves the exact relational boundaries (`categories -> components -> stock_movements`) inside MongoDB collections backed by ACID multi-document transactions (`MongoTransactionManager`).

---

## 2. Collection Schemas & Indexes

### 2.1 `categories` (`com.electrostock.catalog.model.Category`)

| Field | Java / Mongo Type | Index / Constraint | Normalization & Rules |
| --- | --- | --- | --- |
| `id` | `String` (`_id`) | Primary key (`@Id`) | Assigned by MongoDB (`ObjectId` string) |
| `code` | `String` | `@Indexed(unique = true)` | Required; 2–20 chars matching `^[A-Za-z0-9_-]+$`; stored trimmed and uppercased |
| `name` | `String` | Required | 2–80 chars; trimmed |
| `nameNormalized` | `String` | `@Indexed(unique = true)` | `name.trim().toLowerCase(Locale.ROOT)` for case-insensitive uniqueness |
| `description` | `String` | Optional | Max 300 chars; blank converted to `null` |
| `active` | `boolean` | `@Indexed` | Defaults to `true` (soft lifecycle flag) |
| `createdAt` | `Instant` | Timestamp | Set once on creation |
| `updatedAt` | `Instant` | Timestamp | Updated on edit, deactivation, or reactivation |

### 2.2 `components` (`com.electrostock.catalog.model.Component`)

| Field | Java / Mongo Type | Index / Constraint | Normalization & Rules |
| --- | --- | --- | --- |
| `id` | `String` (`_id`) | Primary key (`@Id`) | Assigned by MongoDB |
| `partNumber` | `String` | Required | 2–60 chars matching `^[A-Za-z0-9._/-]+$`; trimmed |
| `partNumberNormalized` | `String` | `@Indexed(unique = true)` | `partNumber.trim().toUpperCase(Locale.ROOT)` for case-insensitive uniqueness |
| `name` | `String` | Required | 2–120 chars; trimmed |
| `categoryId` | `String` | `@Indexed` | Must reference an existing, active category on create/update/reactivate |
| `manufacturer` | `String` | Optional | Max 80 chars |
| `packageType` | `String` | Optional | Max 60 chars |
| `unit` | `String` | Required | Max 20 chars (e.g., `pcs`, `reels`, `m`) |
| `storageLocation` | `String` | `@Indexed` | Required; max 80 chars (e.g., `Rack A / Bin 3`) |
| `reorderThreshold` | `int` | `>= 0` | Validated non-negative (`@Min(0)`) |
| `currentStock` | `int` | Invariant `>= 0` | Starts at `0`; mutated **only** through `StockService` atomic updates |
| `ledgerSequence` | `long` | Monotonic counter | Starts at `0`; atomically incremented (`+1`) on every `findAndModify` stock update |
| `version` | `Long` | `@Version` | Spring Data optimistic locking counter |
| `specifications` | `Map<String, String>` | `LinkedHashMap` | At most 25 entries; key 1–40 chars, value 1–120 chars, case-insensitive unique keys |
| `specificationsText` | `String` | Derived field | `"Key1: Value1 \| Key2: Value2"` for case-insensitive regex search |
| `description` | `String` | Optional | Max 500 chars |
| `active` | `boolean` | `@Indexed` | Defaults to `true` |
| `createdAt` | `Instant` | Timestamp | Set once on creation |
| `updatedAt` | `Instant` | Timestamp | Updated on catalog changes and stock mutations |

### 2.3 `stock_movements` (`com.electrostock.stock.model.StockMovement`)

`stock_movements` is an **append-only audit ledger**. Normal operations never update existing ledger rows.

| Field | Java / Mongo Type | Index / Constraint | Accounting & Audit Purpose |
| --- | --- | --- | --- |
| `id` | `String` (`_id`) | Primary key (`@Id`) | Unique ledger entry ID |
| `componentId` | `String` | `@Indexed` | References `components._id` |
| `partNumber` | `String` | Snapshot | Component part number captured when the movement occurred |
| `componentName` | `String` | Snapshot | Component name captured when the movement occurred |
| `unit` | `String` | Snapshot | Component unit captured when the movement occurred |
| `movementType` | `StockMovementType` | `@Indexed` | One of `RECEIPT`, `ISSUE`, `RETURN`, `ADJUSTMENT` |
| `quantityDelta` | `int` | Non-zero signed int | Positive for `RECEIPT`/`RETURN`, negative for `ISSUE`, positive or negative for `ADJUSTMENT` |
| `quantity` | `int` | `Math.abs(quantityDelta)` | Always positive magnitude (`>= 1`) |
| `balanceBefore` | `int` | `balanceAfter - quantityDelta` | Stock level immediately before this movement |
| `balanceAfter` | `int` | `>= 0` | Stock level returned by atomic `findAndModify` after applying `quantityDelta` |
| `sequenceNumber` | `long` | Causal order | Value of `component.ledgerSequence` returned by the same atomic `findAndModify` |
| `referenceType` | `String` | Optional | Source category (`RECEIPT`, `GOODS_RECEIPT`, `ISSUE`, `RETURN`, `ADJUSTMENT`, or caller-supplied ref type) |
| `referenceNumber` | `String` | `@Indexed` | PO/GRN/work-order/return/audit reference number (max 80 chars) |
| `idempotencyKey` | `String` | `@Indexed(unique = true, sparse = true)` | Optional duplicate-prevention key; `null` entries are excluded by the sparse unique index |
| `reason` | `String` | Conditional | Required for `RETURN` and `ADJUSTMENT` (max 300 chars) |
| `performedBy` | `String` | Actor ID | Resolved from Spring Security `Principal.getName()`, fallback header `X-Actor-Id`, or `"system"` |
| `performedByRole` | `String` | Effective `StockRole` | Role authorized to perform the movement |
| `occurredAt` | `Instant` | `@Indexed` | Timestamp captured when the movement executed |

---

## 3. Catalog Lifecycle & Integrity Rules

1. **Uniqueness**:
   - Category `code` (uppercase) and `nameNormalized` (lowercase) must be globally unique (`409 Conflict` / `DuplicateResourceException` otherwise).
   - Component `partNumberNormalized` (uppercase) must be globally unique (`409 Conflict` otherwise).
2. **Category-Component Dependency**:
   - Creating, updating, or reactivating a component requires an **active** target category (`409 Conflict` if inactive).
   - Deactivating a category is blocked with `409 Conflict` (`BusinessRuleException`) whenever `countByCategoryIdAndActiveTrue(categoryId) > 0`.
3. **Soft Deactivation Instead of Deletion**:
   - Neither categories nor components are hard-deleted, preserving referential history in `stock_movements`.
   - Deactivated components reject all stock movements with `409 Conflict`.
4. **Technical Specifications**:
   - Each key-value entry must have both a non-blank key (`<= 40` chars) and non-blank value (`<= 120` chars).
   - Keys must be unique case-insensitively (`400 Bad Request` on duplicates), capped at 25 specifications per component.

---

## 4. Stock-Accounting & Authorization Rules

### 4.1 Movement Types & Quantity Invariants

Every component starts with `currentStock = 0` and `ledgerSequence = 0`. All balance changes happen exclusively via `StockService`:

| Movement Type | Input DTO / Limit | Signed `quantityDelta` | `reason` Required? | Allowed in `executeBatch`? | Reference Type Default |
| --- | --- | --- | --- | --- | --- |
| `RECEIPT` | `quantity`: `1..1,000,000` | `+quantity` (`> 0`) | No (optional) | Yes | Caller `referenceType` or `"RECEIPT"` (or `"GOODS_RECEIPT"` for verified deliveries) |
| `ISSUE` | `quantity`: `1..1,000,000` | `-quantity` (`< 0`) | No (optional) | Yes | `"ISSUE"` |
| `RETURN` | `quantity`: `1..1,000,000` | `+quantity` (`> 0`) | **Yes** | Yes | `"RETURN"` |
| `ADJUSTMENT` | `quantityDelta != 0` (`-1,000,000..1,000,000`) | `quantityDelta` (`+` or `-`) | **Yes** | **No** (single-component only) | `"ADJUSTMENT"` |

### 4.2 Role Authorization Matrix (`StockAuthorizationService`)

Actor identity is resolved from `HttpServletRequest.getUserPrincipal()` (with verified roles `ADMIN`, `ADMINISTRATOR`, `STOREKEEPER`, `PROCUREMENT_OFFICER`, `REQUESTER`, with optional `ROLE_` prefix) or, for loopback (`127.0.0.1`) local development, an `Authorization: Bearer <STOCK_LOCAL_OPERATOR_TOKEN>` credential (64-character hex value configured in `.env`), which authenticates as `local-stock-operator` (`STOREKEEPER`). Missing or invalid credentials return `401 Unauthorized`; an authenticated principal without a recognized or allowed role fails with `403 Forbidden` (`ForbiddenOperationException`).

| Role | `RECEIPT` | `ISSUE` | `RETURN` | `ADJUSTMENT` |
| --- | --- | --- | --- | --- |
| `ADMIN` | Allowed | Allowed | Allowed | Allowed |
| `STOREKEEPER` (and local operator token) | Allowed | Allowed | Allowed | Allowed |
| `PROCUREMENT_OFFICER` | Allowed | Denied (`403`) | Denied (`403`) | Denied (`403`) |
| `REQUESTER` | Denied (`403`) | Denied (`403`) | Denied (`403`) | Denied (`403`) |
| *Unauthenticated / missing token* | Rejected (`401`) | Rejected (`401`) | Rejected (`401`) | Rejected (`401`) |

### 4.3 Non-Negative Stock & Low-Stock Threshold Rules

- **No Negative Stock**: Whenever `quantityDelta < 0` (`ISSUE` or negative `ADJUSTMENT`), the database update predicate requires `active == true` **and** `currentStock >= Math.abs(quantityDelta)`. If the component is inactive or stock is insufficient, no stock update and no ledger write occur, and HTTP `409 Conflict` (`BusinessRuleException`) is returned.
- **Low-Stock Flag** (`ComponentService.isLowStock`):
  $$\text{lowStock} = \text{active} \land (\text{currentStock} \le \text{reorderThreshold})$$
  Inactive components are never flagged as low stock.
- **Dashboard Shortfall** (`InventoryReportingService`):
  $$\text{shortfall} = \max(0,\; \text{reorderThreshold} - \text{currentStock}), \quad \text{outOfStock} = (\text{currentStock} == 0)$$
  Low-stock watchlist items sort by `outOfStock` first, then descending `shortfall`, then `partNumber`. Total units on hand sums `currentStock` over **active** components only.

---

## 5. Atomicity, Concurrency, Idempotency & Rollback

### 5.1 Atomic Balance + Ledger Sequence Update

Inside `StockService.applySingleMovement`, MongoDB executes a conditional atomic `findAndModify` with `returnNew(true)`:

```text
Query : { _id: componentId, active: true, [currentStock >= |delta| if delta < 0] }
Update: { $inc: { currentStock: delta, ledgerSequence: 1 }, $set: { updatedAt: now } }
```

Because `currentStock` and `ledgerSequence` are updated in a single atomic document operation:
1. Two concurrent threads can never read a stale balance and double-spend the same stock below `0`.
2. `balanceAfter` comes directly from the post-increment document (`balanceBefore = balanceAfter - delta`).
3. Each movement captures a strictly increasing `sequenceNumber = updated.getLedgerSequence()`, giving an exact causal ordering even when two threads commit within the same instant (`Instant.now()`).

### 5.2 Multi-Document ACID Transactions vs. Standalone Compensation

`MongoTransactionConfig` registers `MongoTransactionManager` whenever `electrostock.mongodb.transactions.enabled=true` (the default). `StockService` injects `ObjectProvider<PlatformTransactionManager>` and wraps single movements (`executeMovement`) and batches (`executeBatch`) inside `TransactionTemplate`:

- **Transactional deployment (MongoDB Atlas / replica set)**:
  - Balance update(s) and `stock_movements` insert(s) commit or abort atomically inside one MongoDB transaction.
  - On `executeBatch`, every line is validated (at least 1 item, unique `componentId` per line, `RECEIPT`/`ISSUE`/`RETURN` only, reason required for `RETURN`). If line $k$ fails (e.g., insufficient stock or inactive component), the transaction aborts and **all prior lines roll back automatically** with zero partial stock changes and zero committed ledger entries.
  - If saving a `StockMovement` throws `DuplicateKeyException` (or any `RuntimeException`), `TransactionTemplate` rolls back the `currentStock` and `ledgerSequence` increments cleanly and translates `DuplicateKeyException` into `409 Conflict` (`DuplicateResourceException`).
- **Standalone / non-transactional fallback (`transactionTemplate == null`)**:
  - Single-movement failure after `findAndModify` executes an immediate inverse update (`$inc: { currentStock: -delta }`) on `components`.
  - Batch failure calls `compensateBatch(recorded)` in reverse order to restore each component's `currentStock` (`$inc: { currentStock: -entry.quantityDelta() }`) and remove the temporary uncommitted `StockMovement` documents created earlier in that batch.

### 5.3 Idempotency & Member 3 Procurement Handoff

- **No Stock Change on Purchase Orders**: Creating or approving a Purchase Request or Purchase Order does **not** mutate `components.currentStock`.
- **Exactly-Once Verified Goods Receipts**: Member 3 calls:
  ```java
  StockService.recordVerifiedGoodsReceipt(
      componentId, quantity, deliveryReference, performedBy, role, notes
  )
  ```
  This constructs a deterministic idempotency key:
  ```text
  GOODS_RECEIPT:<trimmed deliveryReference>:<trimmed componentId>
  ```
  Two layers enforce at-most-once application:
  1. Fast pre-check via `stockMovementRepository.existsByIdempotencyKey(...)`.
  2. Database-level sparse unique index on `stock_movements.idempotencyKey`, translating any concurrent race (`DuplicateKeyException`) into `DuplicateResourceException` (`409 Conflict`) and rolling back the stock increment cleanly.

### 5.4 Ledger Reconciliation (`GET /api/stock/components/{componentId}/reconcile`)

`StockService.reconcileComponent(componentId)` verifies ledger integrity:
1. Loads all `stock_movements` for `componentId` and sorts causally by `sequenceNumber` (when both entries have `sequenceNumber > 0`; otherwise falling back to `occurredAt` for pre-sequence legacy rows).
2. Starts from `runningStock = 0` and checks every movement in order:
   - `movement.balanceBefore == runningStock`
   - `movement.balanceAfter == runningStock + movement.quantityDelta`
   - Advances `runningStock += movement.quantityDelta`
3. Reports `balanced = true` if and only if the entire chain is gap-free and `component.currentStock == runningStock`.

---

## 6. Automated Verification Coverage

The rules above are verified across the backend test suites:

- Validation rules (constraints, spec limits, enum parsing, date ranges, delivery refs): [CatalogAndStockValidationTest.java](../backend/src/test/java/com/electrostock/validation/CatalogAndStockValidationTest.java)
- Transaction rollbacks & standalone batch compensation: [StockRollbackTest.java](../backend/src/test/java/com/electrostock/stock/StockRollbackTest.java)
- Multi-threaded over-issue prevention, causal sequence ordering, duplicate goods-receipt races, and concurrent batch depletion: [StockConcurrencyTest.java](../backend/src/test/java/com/electrostock/stock/StockConcurrencyTest.java)
- Single-movement, authorization, and ledger reconciliation rules: [StockServiceTest.java](../backend/src/test/java/com/electrostock/stock/StockServiceTest.java)
- Low-stock dashboard metrics & CSV filtering: [InventoryReportingServiceTest.java](../backend/src/test/java/com/electrostock/reporting/InventoryReportingServiceTest.java)
