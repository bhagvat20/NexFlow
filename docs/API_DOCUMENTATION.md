# NexFlow REST API Documentation

Base URL: `http://localhost:8080/api/v1`

Authentication: `Authorization: Bearer <accessToken>` (except `/auth/login`, `/auth/refresh`, `/auth/logout`, `/actuator/health`).

Every response includes `X-Correlation-Id` header for structured log tracing.

## Error Format

```json
{
  "timestamp": "2026-12-30T09:00:00Z",
  "status": 400,
  "code": "VALIDATION_FAILED",
  "message": "Request validation failed",
  "path": "/api/v1/workflows",
  "correlationId": "a1b2c3d4",
  "fieldErrors": {
    "code": "code must be uppercase alphanumeric with - or _"
  }
}
```

## 1. Authentication (`/auth`)

| Method | Path | Access | Description |
|---|---|---|---|
| `POST` | `/auth/login` | Public | Authenticates email/password, returns JWT access token, opaque refresh token, and user summary |
| `POST` | `/auth/refresh` | Public | Rotates refresh token (old token is immediately revoked) and issues a new access token |
| `POST` | `/auth/logout` | Public/Auth | Revokes provided refresh token and all active tokens for the signed-in user |
| `GET` | `/auth/me` | Authenticated | Returns current user profile and role bindings |
| `PUT` | `/auth/profile` | Authenticated | Updates fullName and jobTitle |
| `POST` | `/auth/change-password` | Authenticated | Validates current password, updates BCrypt hash, revokes refresh tokens |

## 2. Organizations, Users, Roles & Retry Policies

| Method | Path | Access | Description |
|---|---|---|---|
| `GET` | `/organizations` | Authenticated | Lists orgs (all for `SUPER_ADMIN`, own org for others) |
| `POST` | `/organizations` | `SUPER_ADMIN` | Creates a new tenant organization |
| `PUT` | `/organizations/{id}` | `SUPER_ADMIN`, `ADMIN` | Updates org name, settings, or status |
| `GET` | `/roles` | `SUPER_ADMIN`, `ADMIN`, `WORKFLOW_MANAGER` | Lists all RBAC roles |
| `GET` | `/users` | `SUPER_ADMIN`, `ADMIN`, `WORKFLOW_MANAGER` | Paginated, searchable user list (org-scoped) |
| `POST` | `/users` | `SUPER_ADMIN`, `ADMIN` | Creates user with BCrypt password and role bindings |
| `PUT` | `/users/{id}` | `SUPER_ADMIN`, `ADMIN` | Updates user profile/roles |
| `PATCH` | `/users/{id}/status` | `SUPER_ADMIN`, `ADMIN` | Activates or deactivates user |
| `GET` | `/retry-policies` | Authenticated | Lists global + org retry policies |
| `POST` | `/retry-policies` | `SUPER_ADMIN`, `ADMIN` | Creates retry policy with exponential backoff parameters |
| `PUT` | `/retry-policies/{id}` | `SUPER_ADMIN`, `ADMIN` | Updates org retry policy |

## 3. Workflows & Versioning (`/workflows`)

| Method | Path | Access | Description |
|---|---|---|---|
| `GET` | `/workflows` | Authenticated | Paginated list with `status`, `category`, `search` filters + SQL execution stats |
| `GET` | `/workflows/handlers` | Authenticated | Catalog of registered automatic task handlers and default compensations |
| `POST` | `/workflows/validate-definition` | Authenticated | Runs Kahn's DAG cycle detection & parallel stage grouping without saving |
| `GET` | `/workflows/{id}` | Authenticated | Workflow metadata, active version DAG steps, and full version history |
| `POST` | `/workflows` | `SUPER_ADMIN`, `ADMIN` | Creates `DRAFT` workflow + v1 step DAG |
| `PUT` | `/workflows/{id}` | `SUPER_ADMIN`, `ADMIN` | Updates metadata and creates immutable new version if already published |
| `POST` | `/workflows/{id}/validate` | Authenticated | Validates persisted workflow definition |
| `POST` | `/workflows/{id}/activate` | `SUPER_ADMIN`, `ADMIN` | Validates DAG, marks version `PUBLISHED`, sets workflow `ACTIVE` |
| `POST` | `/workflows/{id}/deactivate` | `SUPER_ADMIN`, `ADMIN` | Pauses new scheduled runs (`INACTIVE`) |
| `POST` | `/workflows/{id}/archive` | `SUPER_ADMIN`, `ADMIN` | Archives workflow as read-only historical record |
| `GET` | `/workflows/{id}/versions` | Authenticated | Lists all versions and checksums |
| `POST` | `/workflows/{id}/execute` | `SUPER_ADMIN`, `ADMIN`, `WORKFLOW_MANAGER` | Starts async DAG execution (supports `Idempotency-Key` header, `simulateFailSteps`, `autoCompensateOnFailure`) |

## 4. Executions, Tasks & Recovery

| Method | Path | Access | Description |
|---|---|---|---|
| `GET` | `/executions` | Authenticated | Paginated executions filtered by `workflowId`, `status`, `search` |
| `GET` | `/executions/{id}` | Authenticated | Full execution detail including tasks, retry attempts, and logs |
| `GET` | `/executions/{id}/logs` | Authenticated | Paginated, level/search-filterable execution logs |
| `POST` | `/executions/{id}/cancel` | `SUPER_ADMIN`, `ADMIN`, `WORKFLOW_MANAGER` | Cancels active execution and remaining queued tasks |
| `POST` | `/executions/{id}/compensate` | `SUPER_ADMIN`, `ADMIN`, `WORKFLOW_MANAGER` | Executes reverse-order Saga compensation on completed steps |
| `GET` | `/tasks/failed` | `SUPER_ADMIN`, `ADMIN`, `WORKFLOW_MANAGER` | Lists `FAILED` and `RETRY_SCHEDULED` tasks |
| `GET` | `/tasks/manual` | Authenticated | Lists pending `WAITING_MANUAL` tasks |
| `POST` | `/tasks/{taskId}/retry` | `SUPER_ADMIN`, `ADMIN`, `WORKFLOW_MANAGER` | Dispatches controlled manual retry |
| `POST` | `/tasks/{taskId}/complete` | All roles | Approves/completes manual task and resumes downstream DAG steps |
| `POST` | `/tasks/{taskId}/fail` | All roles | Rejects manual task with failure reason |
| `GET` | `/tasks/{taskId}/retries` | Authenticated | Returns retry attempt history for a task |

## 5. Dashboard, Reports, Audit & Notifications

| Method | Path | Access | Description |
|---|---|---|---|
| `GET` | `/dashboard/summary` | Authenticated | Real-time KPI summary cards |
| `GET` | `/dashboard/charts` | Authenticated | 7-day trend, status breakdown, and step performance |
| `GET` | `/reports/step-performance` | Manager+ | JDBC-aggregated step duration, failures, and retries |
| `GET` | `/reports/failures` | Manager+ | Failure hotspot aggregation by workflow/step/failure type |
| `GET` | `/reports/export` | Manager+ | Downloads executions CSV report |
| `GET` | `/audit-logs` | Manager+ | Searchable immutable audit trail |
| `GET` | `/notifications` | Authenticated | Paginated in-app notifications for current user |
| `GET` | `/notifications/unread-count` | Authenticated | Badge count |
| `PATCH` | `/notifications/{id}/read` | Authenticated | Marks notification read |
| `POST` | `/notifications/read-all` | Authenticated | Marks all user notifications read |
