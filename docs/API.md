# ElectroStock API notes

## Health

`GET http://127.0.0.1:8080/actuator/health`

```json
{"status":"UP"}
```

React requests `/actuator/health` through the Vite proxy. Spring Boot checks MongoDB connectivity and returns HTTP `503` with `{"status":"DOWN"}` if the database is unreachable.

## Categories (`/api/categories`)

- `GET /api/categories?search=&status=ALL|ACTIVE|INACTIVE` — List categories sorted by name, filtered by search text (`code`, `name`, `description`) and active status.
- `GET /api/categories/{id}` — Retrieve one category with its total and active component counts.
- `POST /api/categories` — Create a category (`code`, `name`, optional `description`).
- `PUT /api/categories/{id}` — Update category details.
- `PATCH /api/categories/{id}/deactivate` — Soft-deactivate a category (blocked with `409 Conflict` if active components are still assigned).
- `PATCH /api/categories/{id}/activate` — Reactivate a category.

## Components (`/api/components`)

- `GET /api/components?search=&categoryId=&status=ALL|ACTIVE|INACTIVE&lowStockOnly=false` — List components sorted by part number, filtered by search text (`partNumber`, `name`, `manufacturer`, `packageType`, `unit`, `storageLocation`, technical `specifications`, `description`), category, active status, and optional low-stock filter (`active && currentStock <= reorderThreshold`).
- `GET /api/components/{id}` — Retrieve one component with category details.
- `POST /api/components` — Create a component (`partNumber`, `name`, `categoryId`, `unit`, `storageLocation`, `reorderThreshold`, optional `manufacturer`, `packageType`, `specifications` key-value map, `description`). Requires an active category.
- `PUT /api/components/{id}` — Update component details, specifications, unit, storage location, and reorder threshold.
- `PATCH /api/components/{id}/deactivate` — Soft-deactivate a component.
- `PATCH /api/components/{id}/activate` — Reactivate a component (requires its assigned category to be active).

## Stock Movements (`/api/stock`)

For full collection schemas, accounting invariants, role permissions, idempotency keys, and rollback mechanics, see [Inventory schema and stock-accounting rules](INVENTORY_SCHEMA_AND_ACCOUNTING.md).

Every stock write commits the component's `currentStock` and a new `stock_movements` entry in the same MongoDB transaction (`MongoTransactionManager` on replica-set deployments such as Docker Compose `rs0` or MongoDB Atlas). Stock writes require a verified principal with a server-assigned role or the [local operator token](../README.md#local-stock-writes) as an `Authorization: Bearer` credential. Missing or invalid credentials return `401`; a verified user without permission receives `403`. Competing writes, inactive components, and insufficient stock return `409`.

- `POST /api/stock/receipts` — Record incoming stock (`componentId`, `quantity >= 1`, optional `referenceType`, `referenceNumber`, `idempotencyKey`, `reason`). Also exposed via `StockService.recordVerifiedGoodsReceipt(...)` so Member 3's verified goods receipts update stock exactly once.
- `POST /api/stock/issues` — Record outgoing stock (`componentId`, `quantity >= 1`, optional `referenceNumber`, `reason`). Fails with `409 Conflict` if `currentStock < quantity`.
- `POST /api/stock/returns` — Record returned stock (`componentId`, `quantity >= 1`, required `reason`, optional `referenceNumber`).
- `POST /api/stock/adjustments` — Record manual inventory corrections (`componentId`, non-zero `quantityDelta`, required `reason`, optional `referenceNumber`). Restricted to `ADMIN` / `STOREKEEPER` (`403 Forbidden` otherwise).
- `POST /api/stock/batch` — Execute a multi-component `RECEIPT`, `ISSUE`, or `RETURN` inside one atomic transaction (`items: [{ componentId, quantity }]`). Any line failure rolls back the entire batch.
- `GET /api/stock/movements?componentId=&movementType=&performedBy=&search=&from=&to=` — Query auditable movement ledger entries ordered newest first.
- `GET /api/stock/movements/{id}` — Retrieve a single stock movement record.
- `GET /api/stock/components/{componentId}/reconcile` — Verify that `component.currentStock` matches the sum and balance chain of all immutable `stock_movements` entries.

## Inventory Dashboard & CSV Reports (`/api/reports`)

- `GET /api/reports/dashboard` — Return inventory KPI totals (`totalUnitsOnHand`, `lowStockCount`, `outOfStockCount`), sorted low-stock watchlist items, per-category stock breakdown, movement counts by type, and recent movements.
- `GET /api/reports/inventory/csv?search=&categoryId=&status=ALL|ACTIVE|INACTIVE&lowStockOnly=false` — Download a filtered CSV export of components (`text/csv; charset=UTF-8`).
- `GET /api/reports/movements/csv?componentId=&movementType=&performedBy=&search=&from=&to=` — Download a filtered CSV export of stock movement ledger entries (`text/csv; charset=UTF-8`).
