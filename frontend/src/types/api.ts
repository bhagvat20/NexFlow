export type RoleName = 'SUPER_ADMIN' | 'ADMIN' | 'WORKFLOW_MANAGER' | 'OPERATOR';
export type WorkflowStatus = 'DRAFT' | 'ACTIVE' | 'INACTIVE' | 'ARCHIVED';
export type StepType = 'AUTOMATIC' | 'MANUAL';
export type ExecutionStatus =
  | 'PENDING'
  | 'RUNNING'
  | 'WAITING_MANUAL'
  | 'COMPLETED'
  | 'FAILED'
  | 'COMPENSATING'
  | 'COMPENSATED'
  | 'CANCELLED';
export type TaskStatus =
  | 'PENDING'
  | 'READY'
  | 'RUNNING'
  | 'WAITING_MANUAL'
  | 'COMPLETED'
  | 'FAILED'
  | 'RETRY_SCHEDULED'
  | 'SKIPPED'
  | 'COMPENSATED'
  | 'CANCELLED';

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
}

export interface UserSummary {
  id: number;
  email: string;
  fullName: string;
  jobTitle?: string;
  organizationId: number;
  organizationName: string;
  active: boolean;
  roles: RoleName[];
  lastLoginAt?: string;
  createdAt: string;
}

export interface TokenResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresInMs: number;
  user: UserSummary;
}

export interface Organization {
  id: number;
  name: string;
  slug: string;
  description?: string;
  active: boolean;
  settingsJson?: string;
  createdAt: string;
}

export interface RoleDto {
  id: number;
  name: RoleName;
  description: string;
}

export interface RetryPolicy {
  id: number;
  organizationId?: number;
  name: string;
  description?: string;
  maxAttempts: number;
  initialDelayMs: number;
  backoffMultiplier: number;
  maxDelayMs: number;
  retryableErrors?: string;
}

export interface StepDefinitionRequest {
  stepCode: string;
  name: string;
  description?: string;
  stepOrder: number;
  stepType: StepType;
  handlerKey?: string;
  compensationAction?: string;
  timeoutSeconds: number;
  assignedRole?: string;
  assignedUserId?: number | null;
  retryPolicyId?: number | null;
  configJson?: string;
  dependsOnStepCodes: string[];
}

export interface StepDto {
  id: number;
  stepCode: string;
  name: string;
  description?: string;
  stepOrder: number;
  stepType: StepType;
  handlerKey?: string;
  compensationAction?: string;
  timeoutSeconds: number;
  assignedRole?: string;
  assignedUserId?: number;
  assignedUserName?: string;
  retryPolicyId?: number;
  retryPolicyName?: string;
  configJson?: string;
  dependsOnStepCodes: string[];
}

export interface WorkflowVersion {
  id: number;
  versionNumber: number;
  status: 'DRAFT' | 'PUBLISHED' | 'ARCHIVED';
  changeNote?: string;
  definitionChecksum?: string;
  createdByEmail?: string;
  publishedAt?: string;
  createdAt: string;
  steps: StepDto[];
}

export interface WorkflowSummary {
  id: number;
  organizationId: number;
  organizationName: string;
  code: string;
  name: string;
  description?: string;
  category: string;
  status: WorkflowStatus;
  currentVersionNumber: number;
  stepCount: number;
  scheduleCron?: string;
  scheduleEnabled: boolean;
  lastScheduledAt?: string;
  defaultRetryPolicyName?: string;
  updatedByEmail?: string;
  updatedAt: string;
  executionCount: number;
  failedCount: number;
}

export interface WorkflowDetail {
  id: number;
  organizationId: number;
  organizationName: string;
  code: string;
  name: string;
  description?: string;
  category: string;
  status: WorkflowStatus;
  currentVersionNumber: number;
  scheduleCron?: string;
  scheduleEnabled: boolean;
  lastScheduledAt?: string;
  defaultRetryPolicyId?: number;
  defaultRetryPolicyName?: string;
  createdByEmail?: string;
  updatedByEmail?: string;
  createdAt: string;
  updatedAt: string;
  activeVersion?: WorkflowVersion;
  versions: WorkflowVersion[];
}

export interface ValidationResult {
  valid: boolean;
  errors: string[];
  warnings: string[];
  topologicalOrder: string[];
  executionStages: string[][];
}

export interface HandlerInfo {
  handlerKey: string;
  label: string;
  category: string;
  description: string;
  defaultCompensationAction: string;
}

export interface RetryAttempt {
  id: number;
  attemptNumber: number;
  status: string;
  triggerSource: string;
  delayAppliedMs: number;
  errorMessage?: string;
  triggeredByEmail?: string;
  executedAt: string;
}

export interface TaskExecution {
  id: number;
  executionId: number;
  executionKey: string;
  workflowName: string;
  workflowCode: string;
  stepId: number;
  stepCode: string;
  stepName: string;
  stepOrder: number;
  stepType: StepType;
  handlerKey?: string;
  compensationAction?: string;
  dependsOnStepCodes: string[];
  status: TaskStatus;
  idempotencyKey: string;
  attemptCount: number;
  maxAttempts: number;
  nextRetryAt?: string;
  assignedUserId?: number;
  assignedUserName?: string;
  inputJson?: string;
  outputJson?: string;
  errorMessage?: string;
  failureType?: string;
  compensated: boolean;
  compensationOutput?: string;
  startedAt?: string;
  completedAt?: string;
  durationMs?: number;
  retryAttempts: RetryAttempt[];
}

export interface TaskLog {
  id: number;
  taskExecutionId?: number;
  stepCode?: string;
  level: string;
  category: string;
  message: string;
  metadataJson?: string;
  createdAt: string;
}

export interface ExecutionSummary {
  id: number;
  executionKey: string;
  workflowId: number;
  workflowCode: string;
  workflowName: string;
  versionNumber: number;
  organizationId: number;
  triggerType: 'MANUAL' | 'SCHEDULED' | 'API';
  status: ExecutionStatus;
  triggeredByEmail: string;
  idempotencyKey?: string;
  errorSummary?: string;
  totalTasks: number;
  completedTasks: number;
  failedTasks: number;
  startedAt?: string;
  completedAt?: string;
  durationMs?: number;
  createdAt: string;
}

export interface ExecutionDetail {
  id: number;
  executionKey: string;
  workflowId: number;
  workflowCode: string;
  workflowName: string;
  versionNumber: number;
  organizationId: number;
  organizationName: string;
  triggerType: 'MANUAL' | 'SCHEDULED' | 'API';
  status: ExecutionStatus;
  triggeredByEmail: string;
  idempotencyKey?: string;
  contextJson?: string;
  errorSummary?: string;
  startedAt?: string;
  completedAt?: string;
  durationMs?: number;
  createdAt: string;
  tasks: TaskExecution[];
  logs: TaskLog[];
}

export interface AuditLog {
  id: number;
  organizationId?: number;
  actorUserId?: number;
  actorEmail: string;
  action: string;
  entityType: string;
  entityId?: string;
  summary: string;
  beforeJson?: string;
  afterJson?: string;
  ipAddress?: string;
  createdAt: string;
}

export interface NotificationItem {
  id: number;
  severity: 'INFO' | 'SUCCESS' | 'WARNING' | 'ERROR';
  type: string;
  title: string;
  message: string;
  linkPath?: string;
  read: boolean;
  readAt?: string;
  createdAt: string;
}

export interface DashboardSummary {
  totalWorkflows: number;
  activeWorkflows: number;
  totalExecutions: number;
  runningExecutions: number;
  waitingManualExecutions: number;
  successfulExecutions: number;
  failedExecutions: number;
  compensatedExecutions: number;
  pendingTasks: number;
  totalRetries: number;
  successRatePercent: number;
  avgDurationMs: number;
}

export interface DashboardCharts {
  dailyTrend: { date: string; completed: number; failed: number; total: number }[];
  statusBreakdown: { status: string; count: number }[];
  stepPerformance: StepPerformance[];
}

export interface StepPerformance {
  stepName: string;
  handlerKey: string;
  totalRuns: number;
  failedRuns: number;
  avgDurationMs: number;
  totalRetries: number;
}

export interface FailureHotspot {
  workflowCode: string;
  workflowName: string;
  stepCode: string;
  stepName: string;
  failureType: string;
  failureCount: number;
  lastError?: string;
}
