# React catalog & stock UI — Member 2

Setup, catalog, and stock UI owner: **Ganamoorthy (`Ganamoorthy`)**.

React 19 + Vite 7 application with Spring Boot + MongoDB health checks, Component & Category Catalog workflows, and Stock Movement forms + auditable ledger history. Requires Node.js 22.12+.

```powershell
npm ci
npm run dev
```

Start MongoDB using the [root setup instructions](../README.md#run-on-windows), then start Spring Boot on port 8080. Open http://127.0.0.1:5173 and look for **MongoDB Connected**. Use **Re-check connection** to retry after starting either service.

To record stock locally, enter the token configured using the [stock setup instructions](../README.md#local-stock-writes). The form does not store the token between uses.

## Files

- `src/App.jsx`: sticky top bar, backend/MongoDB health pill, KPI summary cards (including clickable Low-Stock Alerts), and navigation (`Dashboard`, `Components`, `Categories`, `Stock Movements`).
- `src/components/InventoryDashboard.jsx`: inventory summary metrics, low-stock watchlist with quick `Restock`, category stock breakdown, recent ledger activity, and CSV report downloads.
- `src/components/ComponentCatalog.jsx`: component create/edit modal, live `currentStock` & low-stock warning badges, `Low stock only` filter, filtered `Export CSV`, quick `Stock` and `History` drill-down actions, search, category/status filters, and soft-deactivate/activate UI.
- `src/components/CategoryCatalog.jsx`: category create/edit modal, search, status filters, and soft-deactivate/activate UI.
- `src/components/StockMovements.jsx`: auditable stock movement ledger table with search, component, movement-type, user (`performedBy`), and date-range (`from`/`to`) filters, filtered `Export CSV`, entry detail modal, and per-component ledger reconciliation bar.
- `src/components/StockMovementModal.jsx`: modal form to record single receipts, issues, returns, and authorized adjustments (`ADMIN` / `STOREKEEPER`) with live projected-balance & over-issue prevention.
- `src/components/BatchStockModal.jsx`: modal form to commit multi-component receipts, issues, or returns inside a single atomic MongoDB transaction.
- `src/components/Icons.jsx`: inline SVG UI icons.
- `src/api.js`: shared fetch helper and `/api/categories`, `/api/components`, and `/api/stock` client methods.
- `src/styles.css`: responsive styles.
- `vite.config.js`: local `/actuator` and `/api` proxy to Spring Boot (`127.0.0.1:8080`).

## Build

```powershell
npm run build
```

Output: `dist/`. The production host will need to forward `/api` and `/actuator` requests to Spring Boot.
