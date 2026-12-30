# NexFlow — Enterprise Workflow Orchestration & Recovery Engine

## Architecture Document & Implementation Plan

> **Purpose:** Production-oriented enterprise workflow orchestration, execution, failure recovery, and observability platform designed with clear separation of concerns, strict RBAC, idempotent task processing, optimistic locking, and honest engineering guarantees.

---

## 1. System Architecture Overview

```mermaid
flowchart TB
    subgraph Client["Frontend SPA (React + TypeScript + Tailwind + Recharts)"]
        UI["11 Enterprise Pages\n(Login, Dashboard, Designer, Monitor, etc.)"]
        AX["Axios Client + JWT Interceptor\n(Access/Refresh Token Rotation)"]
        UI --> AX
    end

    subgraph Security["Spring Security & Cross-Cutting Layer"]
        CORS["CORS Configuration"]
        JWT["JWT Authentication Filter"]
        RBAC["Role-Based Access Control\n(SUPER_ADMIN, ADMIN, WORKFLOW_MANAGER, OPERATOR)"]
        ERR["Global Exception Handler\n(@RestControllerAdvice)"]
        MDC["Structured Logging (MDC Correlation IDs)"]
    end

    subgraph API["REST API Layer (Controllers + DTOs + Bean Validation)"]
        AC["AuthController"]
        UC["User & Org Controller"]
        WC["Workflow & Version Controller"]
        EC["Execution & Task Controller"]
        RC["Retry & Recovery Controller"]
        NC["Notification & Audit Controller"]
        DC["Dashboard & Report Controller"]
    end

    subgraph Engine["Core Orchestration & Recovery Engine"]
        WE["WorkflowExecutionEngine\n(DAG Dependency Resolver)"]
        TP["Async ThreadPoolTaskExecutor\n(Concurrent Independent Tasks)"]
        RH["TaskHandlerRegistry\n(Automatic & Manual Step Handlers)"]
        RE["RetryRecoveryEngine\n(Exponential Backoff + Compensation)"]
        SE["WorkflowSchedulerService\n(@Scheduled Cron/Interval Trigger)"]
        ID["IdempotencyService\n(Key-Based Deduplication)"]
        TX["Transactional Boundary Manager\n(@Transactional + @Version Optimistic Locking)"]
    end

    subgraph Data["Persistence Layer"]
        JPA["Spring Data JPA / Hibernate"]
        JDBC["JdbcTemplate (Analytics & Aggregations)"]
        DB[("MySQL 8.0\n(H2 MySQL-mode for tests/zero-setup dev)")]
    end

    AX -->|"REST / JSON (HTTPS/HTTP)"| CORS --> JWT --> RBAC --> API
    API --> Engine
    API --> Data
    Engine --> TX --> JPA --> DB
    DC --> JDBC --> DB
    Engine --> MDC
    API --> ERR
```

### Key Architectural Decisions & Honest Engineering Guarantees

1. **At-Least-Once Execution + Idempotency (NOT Claimed "Exactly-Once" Distributed Transactions):**
   - NexFlow does **not** claim distributed 2PC/XA transactions or magic exactly-once delivery across external networks.
   - Instead, each `TaskExecution` carries a deterministic **idempotency key** (`{executionId}:{stepId}:{logicalAttemptGroup}` or caller-supplied key) enforced with a **unique database constraint** and pre-execution check.
   - External/business side effects are simulated through pluggable `TaskHandler` beans that check the idempotency store before executing and record execution receipts inside a local database transaction.
2. **Saga-Style Compensation for Partial Failures:**
   - When a step permanently fails after exhausting retries (or an execution is cancelled mid-flight), completed steps marked with a `compensationAction` execute compensating logic in **reverse topological order** (e.g., `REFUND_PAYMENT`, `RELEASE_INVENTORY`, `VOID_INVOICE`).
   - Database-only state transitions use Spring `@Transactional` with rollback; completed external-like steps use explicit **compensation handlers** so inconsistent workflow states are prevented.
3. **Dependency-Based DAG Execution:**
   - Workflows store steps with explicit `dependsOnStepCodes` edges forming a Directed Acyclic Graph (DAG).
   - Workflow validation performs **cycle detection (Kahn's topological sort)**, orphan/invalid dependency checks, and step configuration checks before allowing activation.
   - At runtime, whenever dependencies complete, **all newly ready independent steps are submitted concurrently** to a bounded `ThreadPoolTaskExecutor`.
4. **Optimistic Locking & Concurrency Safety:**
   - Critical mutable entities (`Workflow`, `WorkflowExecution`, `TaskExecution`) carry `@Version Long version` to prevent lost updates under concurrent worker threads or simultaneous manual retry/cancel requests.
5. **Hybrid Persistence (JPA + JDBC):**
   - JPA/Hibernate manages entity lifecycle, versioning, and relational constraints.
   - `JdbcTemplate` powers high-efficiency reporting and dashboard aggregation queries (time-series execution metrics, retry histograms, average step durations, failure hotspots).
6. **Workflow Versioning:**
   - Each workflow has immutable published snapshots (`WorkflowVersion` v1, v2, ...).
   - Running executions stay pinned to the exact `WorkflowVersion` they started on, allowing admins to design and activate new versions safely without corrupting in-flight executions.
7. **JWT Access + Refresh Token Rotation:**
   - Short-lived signed JWT access tokens (`Authorization: Bearer ...`) and database-backed opaque/hashed refresh tokens supporting logout revocation and secure rotation.
   - BCrypt password hashing (`strength = 10` configurable).
8. **Multi-Tenant Organization Scoping:**
   - Organizations isolate workflows, executions, audit logs, and users.
   - `SUPER_ADMIN` has global cross-organization visibility; `ADMIN`, `WORKFLOW_MANAGER`, and `OPERATOR` are strictly scoped to their organization.

---

## 2. Database Entity-Relationship Design

```mermaid
erDiagram
    ORGANIZATIONS ||--o{ USERS : "employs"
    ORGANIZATIONS ||--o{ WORKFLOWS : "owns"
    ORGANIZATIONS ||--o{ AUDIT_LOGS : "records"
    ROLES ||--o{ USER_ROLES : "assigned"
    USERS ||--o{ USER_ROLES : "has"
    USERS ||--o{ REFRESH_TOKENS : "holds"
    USERS ||--o{ NOTIFICATIONS : "receives"
    USERS ||--o{ TASK_EXECUTIONS : "assigned_to"

    RETRY_POLICIES ||--o{ WORKFLOWS : "default_policy"
    RETRY_POLICIES ||--o{ WORKFLOW_STEPS : "step_override"

    WORKFLOWS ||--o{ WORKFLOW_VERSIONS : "has_versions"
    WORKFLOW_VERSIONS ||--o{ WORKFLOW_STEPS : "contains"
    WORKFLOW_STEPS ||--o{ STEP_DEPENDENCIES : "depends_on"

    WORKFLOWS ||--o{ WORKFLOW_EXECUTIONS : "runs"
    WORKFLOW_VERSIONS ||--o{ WORKFLOW_EXECUTIONS : "pinned_snapshot"
    WORKFLOW_EXECUTIONS ||--o{ TASK_EXECUTIONS : "executes"
    WORKFLOW_STEPS ||--o{ TASK_EXECUTIONS : "instance_of"
    TASK_EXECUTIONS ||--o{ RETRY_ATTEMPTS : "tracks_retries"
    WORKFLOW_EXECUTIONS ||--o{ TASK_LOGS : "logs"
    TASK_EXECUTIONS ||--o{ TASK_LOGS : "step_logs"
```

### Normalized Tables (16 core tables)
1. `organizations` — tenant isolation, slug, active flag, settings JSON
2. `roles` — `SUPER_ADMIN`, `ADMIN`, `WORKFLOW_MANAGER`, `OPERATOR`
3. `users` — email (unique), bcrypt passwordHash, fullName, jobTitle, org_id, active
4. `user_roles` — join table (`user_id`, `role_id`)
5. `refresh_tokens` — hashed token, expiry, revoked flag, user_id
6. `retry_policies` — maxAttempts, initialDelayMs, backoffMultiplier, maxDelayMs, retryableErrors
7. `workflows` — code, name, description, status (`DRAFT`, `ACTIVE`, `INACTIVE`, `ARCHIVED`), org_id, currentVersionNumber, scheduleCron, scheduleEnabled, default_retry_policy_id, version (`@Version`)
8. `workflow_versions` — workflow_id, versionNumber, status (`DRAFT`, `PUBLISHED`, `ARCHIVED`), changeNote, definitionChecksum, createdBy, publishedAt
9. `workflow_steps` — workflow_version_id, stepCode, name, stepOrder, stepType (`AUTOMATIC`, `MANUAL`), handlerKey, compensationAction, timeoutSeconds, assignedRole, assignedUserId, configJson, retry_policy_id, simulateFailureRate (for interactive failure demos)
10. `step_dependencies` — step_id, depends_on_step_id (DAG edges, unique constraint)
11. `workflow_executions` — executionKey (UUID), workflow_id, workflow_version_id, org_id, status (`PENDING`, `RUNNING`, `WAITING_MANUAL`, `PAUSED`, `COMPLETED`, `FAILED`, `COMPENSATING`, `COMPENSATED`, `CANCELLED`), triggerType (`MANUAL`, `SCHEDULED`, `API`), idempotencyKey (unique per org), contextJson, errorSummary, startedAt, completedAt, durationMs, version (`@Version`)
12. `task_executions` — execution_id, step_id, status (`PENDING`, `READY`, `RUNNING`, `WAITING_MANUAL`, `COMPLETED`, `FAILED`, `RETRY_SCHEDULED`, `SKIPPED`, `COMPENSATED`, `CANCELLED`), idempotencyKey (unique), attemptCount, maxAttempts, nextRetryAt, assignedUserId, inputJson, outputJson, errorMessage, failureType, startedAt, completedAt, durationMs, version (`@Version`)
13. `retry_attempts` — task_execution_id, attemptNumber, status, delayAppliedMs, errorMessage, executedAt, triggerSource (`AUTO_BACKOFF`, `MANUAL_RETRY`)
14. `task_logs` — execution_id, task_execution_id (nullable), level (`INFO`, `WARN`, `ERROR`, `DEBUG`), category (`ENGINE`, `TASK`, `RETRY`, `COMPENSATION`, `MANUAL`), message, metadataJson, createdAt
15. `audit_logs` — org_id, actorUserId, actorEmail, action, entityType, entityId, summary, beforeJson, afterJson, ipAddress, createdAt
16. `notifications` — org_id, recipientUserId, severity (`INFO`, `WARNING`, `ERROR`, `SUCCESS`), type (`WORKFLOW_FAILED`, `MANUAL_TASK_ASSIGNED`, `WORKFLOW_COMPLETED`, `RETRY_TRIGGERED`), title, message, linkPath, isRead, readAt, createdAt

---

## 3. Core Workflow Lifecycle & State Machine

### Workflow Definition States
- `DRAFT` → (Validate DAG & steps) → `ACTIVE`
- `ACTIVE` → `INACTIVE` (pauses new scheduled runs; in-flight runs continue)
- `ACTIVE` / `INACTIVE` → `ARCHIVED` (read-only historical record)
- Editing an `ACTIVE` workflow creates a new `DRAFT` `WorkflowVersion` without breaking running executions.

### Workflow Execution States
- `PENDING` → `RUNNING`
- `RUNNING` → `WAITING_MANUAL` (when only manual steps are ready/in-progress)
- `RUNNING` / `WAITING_MANUAL` → `COMPLETED` (all steps succeeded)
- `RUNNING` → `FAILED` (a step exhausted retries and compensation is not auto-triggered or completed)
- `FAILED` / `RUNNING` → `COMPENSATING` → `COMPENSATED` (reverse-order compensation executed)
- `PENDING` / `RUNNING` / `WAITING_MANUAL` / `FAILED` → `CANCELLED`

---

## 4. REST API Surface (`/api/v1`)

| Module | Method & Path | Access |
|---|---|---|
| Auth | `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout`, `GET /auth/me`, `PUT /auth/profile`, `POST /auth/change-password` | Public login/refresh; Auth for rest |
| Orgs & Users | `GET/POST /organizations`, `GET/PUT /organizations/{id}`, `GET/POST/PUT /users`, `GET /roles`, `PATCH /users/{id}/status` | `SUPER_ADMIN`, `ADMIN` (org-scoped) |
| Retry Policies | `GET/POST/PUT /retry-policies` | `ADMIN`, `SUPER_ADMIN` |
| Workflows | `GET/POST /workflows`, `GET/PUT /workflows/{id}`, `POST /workflows/{id}/validate`, `POST /workflows/{id}/activate`, `POST /workflows/{id}/deactivate`, `POST /workflows/{id}/archive`, `GET /workflows/{id}/versions`, `POST /workflows/{id}/versions`, `GET /workflows/{id}/handlers` | Auth read; `ADMIN`/`SUPER_ADMIN` write |
| Executions | `POST /workflows/{id}/execute`, `GET /executions`, `GET /executions/{id}`, `POST /executions/{id}/cancel`, `POST /executions/{id}/compensate`, `GET /executions/{id}/logs`, `GET /executions/{id}/timeline` | Auth read; Manager/Admin trigger & control |
| Tasks & Recovery | `GET /tasks/my-tasks`, `GET /tasks/failed`, `POST /tasks/{taskId}/complete`, `POST /tasks/{taskId}/fail`, `POST /tasks/{taskId}/retry`, `GET /tasks/{taskId}/retries` | Operator for assigned manual; Manager/Admin for retries |
| Dashboard & Reports | `GET /dashboard/summary`, `GET /dashboard/charts`, `GET /reports/executions`, `GET /reports/step-performance`, `GET /reports/failures`, `GET /reports/export` (CSV) | Manager/Admin/SuperAdmin (Operator gets scoped summary) |
| Audit & Notifications | `GET /audit-logs`, `GET /notifications`, `GET /notifications/unread-count`, `PATCH /notifications/{id}/read`, `POST /notifications/read-all` | Scoped by role & org |
| System Settings | `GET/PUT /settings` | `SUPER_ADMIN` |

---

## 5. Seeded Sample Data (Real Backend Data)

On first startup (empty DB), `DataInitializer` seeds:
- **Organization:** `Acme Global Commerce` (plus a second org `Vertex FinOps` to demonstrate tenant isolation)
- **Users (one per role for easy demo/interview walkthrough):**
  - `superadmin@nexflow.io` / `NexFlow@123` (`SUPER_ADMIN`)
  - `admin@nexflow.io` / `NexFlow@123` (`ADMIN`)
  - `manager@nexflow.io` / `NexFlow@123` (`WORKFLOW_MANAGER`)
  - `operator@nexflow.io` / `NexFlow@123` (`OPERATOR`)
- **Retry Policies:** `Fast Transient (3x, 1s, 2x)`, `Resilient Payment (4x, 2s, 2.5x)`, `Strict No-Retry (1x)`
- **Workflows:**
  1. **Order Fulfillment Pipeline** (`ACTIVE`, v2) — `Order Created → Payment Verification → (Inventory Check ∥ Fraud Check) → Invoice Generation → Notification` (demonstrates parallel DAG branches + compensation!)
  2. **Customer Onboarding & KYC** (`ACTIVE`, v1) — `Intake Validation → Document Verification (Manual Operator Task) → Credit Risk Check → Account Provisioning → Welcome Notification`
  3. **Nightly Revenue Reconciliation** (`ACTIVE`, v1, scheduled cron) — `Extract Ledger → Validate Balances → Generate Tax Summary → Archive Report → Notify Finance`
  4. **Refund & Chargeback Recovery** (`DRAFT`, v1) — editable draft in the designer
- **Historical & Live Executions:** Realistic executions across `COMPLETED`, `FAILED`, `WAITING_MANUAL`, `COMPENSATED`, and `CANCELLED` states, with real `TaskExecution` rows, `RetryAttempt` histories, `TaskLog` entries, `AuditLog` trails, and `Notification` alerts.

---

## 6. Frontend Pages (11 Enterprise Views)

Navy (`#0F172A` / `#1E293B`), Enterprise Blue (`#2563EB` / `#3B82F6`), and Crisp White (`#FFFFFF` / `#F8FAFC`) design system with:
1. **Login** (`/login`) — split enterprise hero + credentials form + quick role hint panel
2. **Dashboard** (`/dashboard`) — real-time KPI cards, Recharts area/bar/donut analytics, recent executions, quick actions
3. **Workflow Management** (`/workflows`) — searchable, filterable, paginated table, status badges, clone/activate/archive/execute actions
4. **Workflow Designer** (`/workflows/designer` & `/workflows/:id/designer`) — visual DAG step builder, drag/reorder steps, parallel dependency selector, automatic vs manual step config, retry policy override, compensation action, live validation panel
5. **Workflow Details** (`/workflows/:id`) — DAG graph preview, version history, schedule configuration, trigger execution modal (with custom payload, idempotency key, optional failure simulation flags!), recent runs
6. **Execution Monitoring** (`/executions` & `/executions/:id`) — searchable execution table + detailed execution timeline with Gantt/duration bars, live auto-refresh while running, task payload/output inspector, retry history, logs, cancel/compensate buttons
7. **Failed Tasks** (`/failed-tasks`) — dedicated recovery console showing failed/retry-scheduled tasks, failure reason, backoff schedule, one-click manual retry, bulk inspection, assigned manual operator queue tab
8. **Audit Logs** (`/audit-logs`) — searchable immutable trail by actor, action, entity type, date range with JSON diff drawer
9. **User Management** (`/users`) — users, roles, organizations (Super Admin), create/edit/toggle active status
10. **Reports** (`/reports`) — execution trends, step latency bottlenecks, retry effectiveness, failure distribution charts, CSV export
11. **Profile & Settings** (`/settings`) — profile edit, password change, notification preferences, system settings (Super Admin), retry policy manager (Admin/Super Admin)

---

## 7. Phased Implementation Checklist

- **Phase 1:** Environment setup, architecture doc & MySQL schema (`schema.sql`)
- **Phase 2:** Spring Boot 3.3.5 backend project scaffold, config, JPA/JDBC, error handling, OpenAPI docs
- **Phase 3:** Authentication, JWT access + refresh rotation, RBAC, org scoping, user/org APIs
- **Phase 4:** Workflow, WorkflowVersion, WorkflowStep, DAG validator, RetryPolicy CRUD & versioning APIs
- **Phase 5:** DAG WorkflowExecutionEngine, concurrent ThreadPoolTaskExecutor, idempotency, scheduling, task handlers
- **Phase 6:** Retry & recovery engine (exponential backoff, manual retry, Saga compensation, task logs, notifications, audit logs)
- **Phase 7:** React + TypeScript + Tailwind + Recharts + Axios enterprise frontend (all 11 pages)
- **Phase 8:** Full API integration, real backend seeding, live end-to-end verification
- **Phase 9:** JUnit 5 + Mockito + SpringBootTest tests (auth, workflow validation, DAG execution, retries, compensation, idempotency, RBAC) + live browser testing & screenshots
- **Phase 10:** Final documentation (`README.md`, API docs, ER/architecture diagrams, `.env.example`, test report)
