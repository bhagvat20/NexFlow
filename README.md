# NexFlow — Enterprise Workflow Orchestration & Recovery Engine

[![Java 21](https://img.shields.io/badge/Java-21-0B162C?logo=openjdk)](https://adoptium.net/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3.5-2563EB?logo=springboot)](https://spring.io/projects/spring-boot)
[![React](https://img.shields.io/badge/React-18%20%2B%20TypeScript-1D4ED8?logo=react)](https://react.dev/)
[![License](https://img.shields.io/badge/Portfolio-MScIT%20Enterprise-10B981)](#)

**NexFlow** is a production-oriented enterprise workflow orchestration, monitoring, and failure recovery platform. Organizations can visually design Directed Acyclic Graph (DAG) workflows with parallel branches and manual operator approvals, execute them asynchronously, detect failures, apply exponential backoff retries, prevent duplicates with idempotency keys, and safely reverse partial failures using Saga-style compensation.

---

## Core Engineering Highlights

- **DAG Execution Engine (`WorkflowExecutionEngine` & `DagValidator`)** — Validates workflow graphs with Kahn's topological sort (cycle detection, orphan checks) before activation and submits independent ready steps concurrently to a bounded `ThreadPoolTaskExecutor`.
- **At-Least-Once + Idempotency (Honest Guarantees)** — NexFlow intentionally avoids claiming magic distributed 2PC/XA transactions or exactly-once external delivery. Every execution and task enforces a unique database-backed `idempotencyKey` to prevent duplicate processing.
- **Retry Policies & Exponential Backoff** — Configurable `maxAttempts`, `initialDelayMs`, `backoffMultiplier`, and `maxDelayMs` per workflow or per step, polled automatically by `WorkflowSchedulerService`.
- **Saga Compensation for Partial Failures** — Completed steps carry `compensationAction` handlers (`PAYMENT_REFUND`, `INVENTORY_RELEASE`, `INVOICE_VOID`, etc.) executed in **reverse topological order** either automatically or on-demand from the UI.
- **Workflow Versioning** — Editing an `ACTIVE` workflow publishes an immutable new `WorkflowVersion` snapshot while keeping in-flight executions pinned to the version they started on.
- **Optimistic Locking** — `@Version` on `Workflow`, `WorkflowExecution`, and `TaskExecution` prevents race conditions under concurrent worker threads and simultaneous operator actions.
- **Hybrid Persistence (JPA + JDBC)** — Hibernate/JPA manages entities and transactions; `JdbcTemplate` powers fast SQL aggregations for dashboards, step performance reports, failure hotspots, and CSV exports.
- **Multi-Tenant RBAC + JWT Rotation** — Four roles (`SUPER_ADMIN`, `ADMIN`, `WORKFLOW_MANAGER`, `OPERATOR`), BCrypt passwords, short-lived JWT access tokens, and SHA-256-hashed rotating refresh tokens with revocation on logout/password change.
- **Observability & Auditability** — MDC correlation IDs (`X-Correlation-Id`), structured task logs, immutable audit trail, and in-app notifications.

---

## Architecture Overview

See full diagrams and design decisions in [docs/ARCHITECTURE_AND_PLAN.md](docs/ARCHITECTURE_AND_PLAN.md).
- REST API reference: [docs/API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md)
- MySQL 8.0 Schema: [database/schema.sql](database/schema.sql)
- Sample seed SQL: [database/sample_data.sql](database/sample_data.sql)
- Environment variable template: [.env.example](.env.example)

---

## Demo Accounts (Password: `NexFlow@123`)

| Role | Email | Capabilities |
|---|---|---|
| **Super Admin** | `superadmin@nexflow.io` | Full cross-organization visibility, org creation, users, workflows, settings |
| **Administrator** | `admin@nexflow.io` | Design, validate, version, activate workflows; manage org users & retry policies |
| **Workflow Manager** | `manager@nexflow.io` | Trigger runs, monitor timelines, retry failed tasks, execute compensation, export reports |
| **Operator** | `operator@nexflow.io` | View and approve/reject assigned manual tasks (e.g., KYC Document Verification) |

> A second tenant (`Vertex FinOps`, `finops-admin@vertex.io`) is seeded to demonstrate strict multi-tenant organization isolation.

---

## Running Backend & Frontend Separately

### Prerequisites
- Java 21 (Temurin / OpenJDK)
- Apache Maven 3.9+
- Node.js 20+ and npm
- *(Optional)* MySQL 8.0 or Docker Compose (zero-setup `dev` profile runs automatically on H2 in MySQL compatibility mode)

### 1. Start the Backend (Spring Boot 3.3.5)

**Option A — Zero-Setup Dev Profile (H2 MySQL-mode, default):**
```bash
cd backend
mvn spring-boot:run
```

**Option B — Production MySQL 8.0 Profile:**
```bash
# Start MySQL via Docker Compose (or your local MySQL 8.0 server)
docker compose up -d

cd backend
SPRING_PROFILES_ACTIVE=mysql \
DB_URL="jdbc:mysql://localhost:3306/nexflow?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC" \
DB_USERNAME=nexflow_user \
DB_PASSWORD=nexflow_password \
mvn spring-boot:run
```

The backend runs on **`http://localhost:8080`** (health check: `GET /actuator/health`).

### 2. Start the Frontend (React + TypeScript + Vite)

```bash
cd frontend
npm install
npm run dev
```

Open **`http://localhost:5173`** in your browser. Vite proxies `/api` requests automatically to `http://localhost:8080`.

### 3. Run Automated Tests

```bash
cd backend
mvn test
```

Runs JUnit 5 unit tests (`DagValidatorTest`, `RetryPolicyTest`) and full Spring Boot integration tests (`NexFlowIntegrationTest` covering JWT refresh rotation, RBAC 403 enforcement, workflow DAG activation, idempotency deduplication, failure simulation, and Saga compensation).

---

## Interactive Failure Recovery Walkthrough (Interview Demo)

1. Sign in as **Administrator** (`admin@nexflow.io` / `NexFlow@123`).
2. Open **Workflows → Order Fulfillment Pipeline**.
3. Notice the live **DAG Architecture** with parallel `Inventory Check` and `Fraud Risk Check` branches.
4. Click **Execute Workflow**, select `PAYMENT_VERIFY` under **Simulate Failure**, leave **Auto-Compensate** unchecked, and click **Start Execution**.
5. Watch the live timeline auto-poll as `ORDER_CREATED` succeeds, `PAYMENT_VERIFY` fails and schedules exponential backoff retries, and finally pauses in `FAILED`.
6. Click **Retry** to verify controlled manual recovery (or click **Compensate** to trigger reverse-order rollback of completed steps).
7. Inspect **Audit Logs**, **Reports (CSV Export)**, and the **Notifications** bell.
8. Sign in as **Operator** (`operator@nexflow.io`) to approve the pending manual **Document Verification** task in `Customer Onboarding & KYC` (`EX-1012M`) and watch the downstream automated steps complete!

---

## Project Structure

```text
nexflow/
├── backend/                  # Spring Boot 3.3.5 + Java 21 REST API & Engine
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/nexflow/
│       │   ├── config/       # Async pool, MDC filter, DataInitializer
│       │   ├── controller/   # REST controllers (/api/v1/...)
│       │   ├── domain/       # JPA entities & enums
│       │   ├── dto/          # Java 21 record DTOs with Bean Validation
│       │   ├── engine/       # DAG validator, ExecutionEngine, Scheduler, Handlers
│       │   ├── exception/    # Centralized @RestControllerAdvice
│       │   ├── repository/   # Spring Data JPA repositories
│       │   ├── security/     # JWT service, filter, RBAC SecurityConfig
│       │   └── service/      # Business services + JDBC analytics
│       └── test/java/        # JUnit 5 + SpringBootTest + MockMvc tests
├── frontend/                 # React 18 + TypeScript + Tailwind + Recharts
│   └── src/
│       ├── components/       # AppLayout, DagPreview, StatusBadge, States
│       ├── context/          # AuthContext (JWT + refresh rotation)
│       ├── lib/              # Axios interceptor & format helpers
│       ├── pages/            # All 11 enterprise pages
│       └── types/            # Shared TypeScript API contracts
├── database/                 # schema.sql & sample_data.sql
├── docs/                     # Architecture, ER diagrams, API docs, screenshots
├── docker-compose.yml        # Optional MySQL 8.0 container
└── .env.example              # Environment variable configuration template
```
