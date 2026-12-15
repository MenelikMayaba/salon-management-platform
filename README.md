# Salon Management Platform

Multi-tenant salon management system: sales, payments, inventory, commissions, and a double-entry accounting core that owns all financial truth.

## Tech stack

| Layer | Choice |
| ----- | ------ |
| Backend | Java 17, Spring Boot 3.5.x |
| Database | MySQL 8.4 LTS — InnoDB, utf8mb4, READ COMMITTED |
| Schema | Hibernate `ddl-auto` (`update` dev → `validate` prod) |
| Auth | Spring Security + JWT; layered authorization (`@PreAuthorize` + `BusinessAuthorizationService` + row checks) |
| Config | `application.properties` |
| Tests | JUnit 5, Mockito, integration tests against `sms_test` on local MySQL (never H2) |
| Frontend | Angular + TypeScript |

## Machine setup

- **JDK 17+**: the project targets Java 17 (`--release 17`), matching the machine-default `JAVA_HOME`. Any JDK 17 or newer builds it.
- **MySQL 8.0+** running locally with two schemas: `sms_db` (dev) and `sms_test` (tests). Tests fail fast if MySQL is not running.
- **Database credentials** are hardcoded in `application.properties` for local development (explicit project decision). Before any production deployment this must change — see phase 9.

## Run locally

### 1. Start MySQL

Start the local MySQL service before running either the backend or tests. The application expects these schemas to exist:

- `sms_db` for development
- `sms_test` for integration tests

The current development datasource settings are in `src/main/resources/application.properties`.

### 2. Run the backend

From the repository root:

```powershell
cd C:\Users\User\projects\salon-management-platform
mvn spring-boot:run
```

The backend listens on port `8081` in this local configuration.

This project does not currently include a Maven wrapper (`mvnw`), so the machine-local `mvn` installation is required.

### 3. Run the frontend

The frontend requires the portable Node.js runtime because the system Node version is not supported by the current Angular toolchain.

From a new PowerShell terminal:

```powershell
cd C:\Users\User\projects\salon-management-platform\frontend
$env:PATH = "C:\Users\User\tools\node-v24.22.3;$env:PATH"
npm install
npm start -- --host 127.0.0.1 --port 4200
```

Then open:

```text
http://127.0.0.1:4200/
```

`npm install` is required only when dependencies have not been installed or after dependency changes.

### 4. How the frontend reaches the backend

The Angular environment files use `/api/v1` by default. During development, `frontend/proxy.conf.json` forwards `/api` requests to:

```text
http://localhost:8081
```

Therefore the backend must be running on port `8081` before login, refresh, business, or other API workflows can work.

The refresh token is an HttpOnly cookie scoped to `/api/v1/auth`. Local development uses a non-secure cookie because the frontend and backend use HTTP. Production must use HTTPS and set:

```text
REFRESH_COOKIE_SECURE=true
```

### 5. Run tests

Backend tests from the repository root:

```powershell
cd C:\Users\User\projects\salon-management-platform
mvn test
```

Frontend tests:

```powershell
cd C:\Users\User\projects\salon-management-platform\frontend
$env:PATH = "C:\Users\User\tools\node-v24.22.3;$env:PATH"
npm test -- --watch=false
```

Frontend production build:

```powershell
cd C:\Users\User\projects\salon-management-platform\frontend
$env:PATH = "C:\Users\User\tools\node-v24.22.3;$env:PATH"
npm run build
```

### 6. Port conflicts

If port `8081` or `4200` is already in use, identify the owning process before stopping it. Do not stop a process only because it uses the port; another application may legitimately own it.

```powershell
Get-NetTCPConnection -LocalPort 8081,4200 -State Listen
Get-CimInstance Win32_Process -Filter "ProcessId=<pid>" | Select-Object ProcessId,Name,CommandLine
```

After verifying that the command line is the intended salon backend or frontend process, stop it with:

```powershell
Stop-Process -Id <pid> -Force
```

## Documentation

Build from these docs in order — each phase doc contains its schema contract, tasks, tests, and verification checklist.

- **[docs/blueprint.md](docs/blueprint.md)** — the full technical blueprint: decisions, schema contract, authorization model, transaction workflows, API surface, MySQL operational notes.
- Phase docs (`docs/phases/`):
  1. [Project foundation](docs/phases/phase-01-project-foundation.md)
  2. [Authentication and business isolation](docs/phases/phase-02-authentication-and-business-isolation.md)
  3. [Catalogue and employees](docs/phases/phase-03-catalogue-and-employees.md)
  4. [Accounting foundation](docs/phases/phase-04-accounting-foundation.md)
  5. [Sales and payments](docs/phases/phase-05-sales-and-payments.md)
  6. [Inventory and suppliers](docs/phases/phase-06-inventory-and-suppliers.md)
  7. [Commissions and expenses](docs/phases/phase-07-commissions-and-expenses.md)
  8. [Reporting](docs/phases/phase-08-reporting.md)
  9. [Production readiness](docs/phases/phase-09-production-readiness.md)

## Build order

Phases are **sequential**. Sales and reporting depend on the accounting core — phase 4 (accounting) must land before phase 5, or the sales module will invent its own financial logic. The milestone that matters: create business → catalogue → combined sale with split payment → weighted-average inventory → balanced journal entries → a P&L that reconciles with the ledger.

## Non-negotiables (blueprint §11)

`BigDecimal`/`DECIMAL` for money. `BIGINT` auto-increment ids. `DATETIME(6)` UTC timestamps — never `TIMESTAMP`. Posted journal entries are immutable; corrections are reversals. No financial report from anything but the ledger. `SELECT ... FOR UPDATE` on stock balances and `sequence_counters`. `idempotency_key` on payments. `business_id` never trusted from the client. Real MySQL for integration tests — never H2. `ddl-auto` never writes production schema.
