# ElectroStock

Electronics inventory and procurement management university project.

**Current milestone: inventory workspace with team login and role-based access.**

| Member | Name / GitHub | Setup ownership |
| --- | --- | --- |
| 1 | Dilukshan / `gitcivilian` | Spring Boot foundation, build tooling, repository documentation |
| 2 | Ganamoorthy / `Ganamoorthy` | React/Vite foundation, landing page, backend connection check |
| 3 | Name / GitHub to be added | Supplier and procurement module; work planned |

The inventory workspace and user accounts use MongoDB. Member 3's supplier and procurement module remains planned.

## Separate tasks for the three members

Each member owns the Spring Boot APIs, React screens, tests, and documentation for their assigned features. Checked items are implemented; unchecked items are planned.

### Member 1 — Dilukshan (`gitcivilian`)

**Ownership: authentication, users/roles, and application integration.**

- [x] Set up the Spring Boot backend, Maven launchers, and health endpoint test.
- [x] Initialize Git rules, shared setup documentation, and backend CI.
- [x] Implement user persistence and secure password hashing.
- [x] Implement login/logout and server-side authorization with Spring Security.
- [x] Define administrator, storekeeper, requester, and procurement-officer permissions.
- [x] Build login, profile, and administrator user/role management screens.
- [x] Integrate protected navigation and shared access/error states.
- [x] Test authentication and restricted endpoints.
- [x] Coordinate CI, deployment configuration, and final setup documentation.

### Member 2 — Ganamoorthy (`Ganamoorthy`)

**Ownership: component catalog, stock management, and inventory reporting.**

- [x] Set up React/Vite, the landing page, and basic responsive styles.
- [x] Add the backend connection check, frontend build instructions, and frontend CI.
- [x] Implement component/category records and create, edit, search, filter, and deactivate workflows.
- [x] Add component specifications, units, storage locations, and reorder thresholds.
- [x] Implement stock receipts, issues, returns, and authorized adjustments.
- [x] Update stock balances and the transaction ledger atomically; prevent insufficient-stock issues.
- [x] Build stock movement forms and auditable history screens.
- [x] Implement low-stock indicators, inventory dashboard data, and filtered CSV reports.
- [x] Test validation, stock rollback, and concurrent stock updates.
- [x] Document the inventory schema and stock-accounting rules.

### Member 3 — name and GitHub account to be added

**Ownership: suppliers, procurement, and goods receipts. All tasks are planned.**

- [ ] Set up the supplier/procurement module structure and agree its API contracts.
- [ ] Implement supplier records and create, edit, search, and deactivate screens.
- [ ] Implement purchase requests with requested items and justification.
- [ ] Add authorized approval/rejection and request-status tracking.
- [ ] Create purchase orders from approved requests with supplier and order-line details.
- [ ] Implement verified goods receipts and partial-delivery tracking.
- [ ] Reuse Member 2's stock service so verified deliveries update inventory exactly once.
- [ ] Build procurement status views, dashboard data, and filtered reports.
- [ ] Test invalid status transitions, over-deliveries, and duplicate receipt prevention.
- [ ] Document procurement workflows and prepare the request-to-delivery demonstration.

### Shared responsibilities and handoffs

- All three members agree on the MongoDB document model, indexes, and API conventions.
- Member 1 provides user identity and permission rules to Members 2 and 3.
- Members 2 and 3 agree on the stock receipt service and delivery references before goods-receipt implementation.
- Review rotation: Member 1 reviews Member 2, Member 2 reviews Member 3, and Member 3 reviews Member 1.
- Everyone maintains meeting logs, tests the integrated application, and contributes to the final report and viva demonstration.

## Included now

- Java 21 + Spring Boot 3.5.7 application with a health endpoint.
- Local MongoDB 8.0 with an `electrostock` database and a dedicated application user.
- React 19 + TypeScript + Vite 7 workspace showing backend connectivity, component/category catalogs, stock ledger, and inventory dashboard.
- Project-local Maven launchers and npm lockfile.
- Git ignore/formatting rules, setup documentation, and GitHub Actions builds.
- Team ownership and meeting-log template.

## Run on Windows

Install JDK 21, Node.js 22.12+ with npm, and Docker Desktop with Linux containers. Git is required for collaboration. Maven downloads automatically on first use; internet access is needed for dependencies.

**Database — from the repository root**

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\initialize-local-env.ps1
docker compose up -d --wait
```

The setup script generates two local passwords in the Git-ignored `.env` file without printing them. Compose starts a local single-node MongoDB replica set so stock transactions work, and gives `electrostock_app` read/write access only to `electrostock`. Keep `.env` private. Run `docker compose stop` to stop MongoDB without losing data. If upgrading from the previous Compose setup, back up the database and rerun `docker compose up -d --wait` with the same `.env` and volume; do not remove the volume.

Open two PowerShell terminals from the repository root.

**Backend**

Before the first start, set up the [initial administrator account](#first-sign-in).

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

**Frontend**

```powershell
cd frontend
npm ci
npm run dev
```

Open **http://127.0.0.1:5173**. Backend health: **http://127.0.0.1:8080/actuator/health**. Stop servers using `Ctrl+C`.

Vite forwards `/actuator` and `/api` requests to Spring Boot on port 8080. Both servers bind to loopback for local development.

On Linux/macOS, copy `.env.example` to `.env` and replace both placeholders with different random hex passwords (for example, generate each with `openssl rand -hex 32`). Use the same Compose command, then run `sh ./mvnw spring-boot:run` inside `backend`. The launcher requires `curl`, `tar`, and `sha512sum` or `shasum`. Maven 3.9.11 is downloaded to ignored `backend/.tools/` and checksum-verified.

## First sign-in

Before your first Spring Boot startup, add `ELECTROSTOCK_BOOTSTRAP_ADMIN_PASSWORD` to the Git-ignored root `.env` or set it in the backend environment. Use a unique random value of at least 12 characters and at most 72 UTF-8 bytes (32 random bytes encoded as hex is a suitable choice). Startup creates the `admin` account once; changing this setting does not reset an existing account. Remove the bootstrap setting after creation and keep the password in a password manager. Sign in as `admin` and use **Manage users** to create named accounts. The old local stock operator token is no longer used.

| Role | Inventory access |
| --- | --- |
| Administrator | Manage users and roles, edit the catalog, and record all stock movements |
| Storekeeper | Edit the catalog and record all stock movements |
| Procurement officer | Record stock receipts (including batch receipts) and view inventory |
| Requester | View inventory, stock history, and reports |

If you override `MONGODB_URI`, use a MongoDB replica set or sharded cluster for stock writes. A standalone MongoDB server cannot commit both writes together.

### Deployment configuration

Serve the built React app and proxy `/api` and `/actuator/health` from the **same HTTPS origin**. Keep Spring Boot and MongoDB on a private network or on loopback, configure the MongoDB URI and the bootstrap password through your secret store, and set `SESSION_COOKIE_SECURE=true`. Rate-limit `POST /api/auth/login` at the HTTPS proxy. Sessions expire after 30 minutes of inactivity and are held in the backend process; restarting it signs users out. Use one backend instance unless you add shared session storage.

## Verify

```powershell
# In backend
.\mvnw.cmd clean verify

# In frontend
npm run build
```

Backend unit and security tests run without MongoDB. CI also starts the local replica set to verify account persistence, transaction rollback, and concurrent stock issues. To run those integration tests locally, set `STOCK_TEST_MONGODB_URI` to a disposable test database on a replica set before running Maven. To verify the live application connection, open the health URL above and expect `{"status":"UP"}`. The frontend build generates `frontend/dist/`; a static deployment needs a reverse proxy for backend requests.

## Structure

```text
backend/       Spring Boot application, health test, Maven launchers
frontend/      React landing page, shared fetch helper, Vite configuration
infra/mongo/   MongoDB initialization for local development
docs/          Scope, member ownership, endpoint notes, meeting-log template
.github/       CI build workflow
```

## Team workflow

Use separate feature branches and pull requests for each setup task, then merge reviewed work into `main`. Branch labels document task ownership; commit authors reflect the account that actually prepared the changes.

- [Team plan](docs/TEAM_PLAN.md)
- [Project plan](docs/PROJECT_PLAN.md)
- [Endpoint notes](docs/API.md)
- [Inventory schema and stock-accounting rules](docs/INVENTORY_SCHEMA_AND_ACCOUNTING.md)
- [Meeting log](docs/MEETING_LOG.md)
- [Contribution guide](CONTRIBUTING.md)
- [Backend README](backend/README.md)
- [Frontend README](frontend/README.md)
