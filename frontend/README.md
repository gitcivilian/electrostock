# React + TypeScript catalog & stock UI — Member 2

Setup, catalog, and stock UI owner: **Ganamoorthy (`Ganamoorthy`)**.

React 19 + TypeScript + Vite 7 application with Spring Boot + MongoDB health checks, Component & Category Catalog workflows, Inventory Dashboard & CSV exports, and Stock Movement forms + auditable ledger history. Requires Node.js 22.12+.

```powershell
npm ci
npm run dev
```

Start MongoDB using the [root setup instructions](../README.md#run-on-windows), then start Spring Boot on port 8080. Open http://127.0.0.1:5173 and look for **MongoDB Connected**. Use **Re-check connection** to retry after starting either service.

Use the [first sign-in instructions](../README.md#first-sign-in) to create the first administrator, then sign in through the React app. Available catalog, stock, and account actions depend on your role.

## Files

- `src/types.ts`: strict TypeScript domain interfaces matching Spring Boot catalog, stock ledger, reconciliation, and reporting DTOs.
- `src/api.ts`: typed shared fetch helper and `/api/categories`, `/api/components`, `/api/stock`, and `/api/reports` client methods.
- `src/App.tsx`: command sidebar, sticky topbar, Light/Dark theme toggle, backend/MongoDB health pill, Quick Stock action, KPI summary cards, and navigation (`Dashboard`, `Components`, `Categories`, `Stock Movements`).
- `src/components/InventoryDashboard.tsx`: inventory summary metrics, visual ledger/coverage distribution bars, low-stock watchlist with quick `Restock`, category stock breakdown, recent ledger activity, and CSV report downloads.
- `src/components/ComponentCatalog.tsx`: responsive component card-grid view, create/edit modal, live `currentStock` gauges & low-stock warning badges, `Low stock only` filter, filtered `Export CSV`, quick `Stock` and `History` drill-down actions, search, category/status filters, and soft-deactivate/activate UI.
- `src/components/CategoryCatalog.tsx`: category create/edit modal, part-density bars, search, status filters, and soft-deactivate/activate UI.
- `src/components/StockMovements.tsx`: auditable stock movement ledger table with search, component, movement-type, operator (`performedBy`), and date-range (`from`/`to`) filters, filtered `Export CSV`, entry detail modal, and per-component ledger reconciliation bar.
- `src/components/StockMovementModal.tsx`: modal form to record single receipts, issues, returns, and authorized adjustments (`ADMIN` / `STOREKEEPER`) with live projected-balance & over-issue prevention.
- `src/components/BatchStockModal.tsx`: modal form to commit multi-component receipts, issues, or returns inside a single atomic MongoDB transaction.
- `src/components/Icons.tsx`: typed inline SVG UI icons.
- `src/styles.css`: responsive Light/Dark design system.
- `tsconfig.json` & `vite.config.ts`: strict TypeScript and local `/actuator` + `/api` Vite proxy configuration (`127.0.0.1:8080`).

## Typecheck & Build

```powershell
npm run typecheck
npm run build
```

Output: `dist/`. The production host will need to forward `/api` and `/actuator` requests to Spring Boot.
