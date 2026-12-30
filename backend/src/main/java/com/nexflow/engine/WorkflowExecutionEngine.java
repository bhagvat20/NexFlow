package com.nexflow.engine;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexflow.domain.entity.*;
import com.nexflow.domain.enums.*;
import com.nexflow.dto.ExecutionDtos.ExecuteWorkflowRequest;
import com.nexflow.dto.ExecutionDtos.ManualTaskActionRequest;
import com.nexflow.engine.TaskHandlerRegistry.HandlerExecutionResult;
import com.nexflow.exception.ApiException;
import com.nexflow.exception.ResourceNotFoundException;
import com.nexflow.repository.*;
import com.nexflow.security.SecurityUtils;
import com.nexflow.security.UserPrincipal;
import com.nexflow.service.AuditService;
import com.nexflow.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Executor;

@Service
public class WorkflowExecutionEngine {

    private static final Logger log = LoggerFactory.getLogger(WorkflowExecutionEngine.class);

    private final WorkflowRepository workflowRepository;
    private final WorkflowVersionRepository versionRepository;
    private final WorkflowExecutionRepository executionRepository;
    private final TaskExecutionRepository taskExecutionRepository;
    private final RetryAttemptRepository retryAttemptRepository;
    private final TaskLogRepository taskLogRepository;
    private final UserRepository userRepository;
    private final TaskHandlerRegistry handlerRegistry;
    private final AuditService auditService;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate txTemplate;
    private final Executor taskExecutor;

    public WorkflowExecutionEngine(WorkflowRepository workflowRepository,
                                   WorkflowVersionRepository versionRepository,
                                   WorkflowExecutionRepository executionRepository,
                                   TaskExecutionRepository taskExecutionRepository,
                                   RetryAttemptRepository retryAttemptRepository,
                                   TaskLogRepository taskLogRepository,
                                   UserRepository userRepository,
                                   TaskHandlerRegistry handlerRegistry,
                                   AuditService auditService,
                                   NotificationService notificationService,
                                   ObjectMapper objectMapper,
                                   TransactionTemplate txTemplate,
                                   @Qualifier("workflowTaskExecutor") Executor taskExecutor) {
        this.workflowRepository = workflowRepository;
        this.versionRepository = versionRepository;
        this.executionRepository = executionRepository;
        this.taskExecutionRepository = taskExecutionRepository;
        this.retryAttemptRepository = retryAttemptRepository;
        this.taskLogRepository = taskLogRepository;
        this.userRepository = userRepository;
        this.handlerRegistry = handlerRegistry;
        this.auditService = auditService;
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
        this.txTemplate = txTemplate;
        this.taskExecutor = taskExecutor;
    }

    public Long startExecution(UserPrincipal actor, Long workflowId, ExecuteWorkflowRequest req, TriggerType triggerType) {
        Map<String, Object> ctx = new LinkedHashMap<>();
        if (req != null && req.payload() != null) {
            ctx.putAll(req.payload());
        }
        if (req != null && req.simulateFailSteps() != null && !req.simulateFailSteps().isEmpty()) {
            ctx.put("_simulateFailSteps", new ArrayList<>(req.simulateFailSteps()));
        }
        if (req != null && req.autoCompensateOnFailure()) {
            ctx.put("_autoCompensate", true);
        }

        String requestedIdem = (req != null && req.idempotencyKey() != null && !req.idempotencyKey().isBlank())
                ? req.idempotencyKey().trim() : null;

        Long executionId = txTemplate.execute(status -> {
            Workflow wf = workflowRepository.findById(workflowId)
                    .orElseThrow(() -> new ResourceNotFoundException("Workflow not found: " + workflowId));
            if (actor != null) {
                SecurityUtils.assertOrgAccess(actor, wf.getOrganization().getId());
            }
            if (wf.getStatus() != WorkflowStatus.ACTIVE) {
                throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_NOT_ACTIVE",
                        "Only ACTIVE workflows can be executed. Current status: " + wf.getStatus());
            }

            // Execution-level idempotency check
            if (requestedIdem != null) {
                Optional<WorkflowExecution> existing = executionRepository
                        .findByOrganizationIdAndIdempotencyKey(wf.getOrganization().getId(), requestedIdem);
                if (existing.isPresent()) {
                    log.info("Idempotent execution request matched existing key={}, executionId={}",
                            requestedIdem, existing.get().getId());
                    return existing.get().getId();
                }
            }

            int targetVersion = (req != null && req.versionNumber() != null)
                    ? req.versionNumber() : wf.getCurrentVersionNumber();
            WorkflowVersion version = versionRepository.findByWorkflowIdAndVersionNumber(wf.getId(), targetVersion)
                    .orElseThrow(() -> new ResourceNotFoundException("Workflow version not found: v" + targetVersion));

            WorkflowExecution exec = new WorkflowExecution();
            exec.setExecutionKey("EX-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            exec.setWorkflow(wf);
            exec.setWorkflowVersion(version);
            exec.setOrganization(wf.getOrganization());
            exec.setTriggeredBy(actor != null ? userRepository.findById(actor.getId()).orElse(null) : null);
            exec.setTriggerType(triggerType);
            exec.setStatus(ExecutionStatus.RUNNING);
            exec.setIdempotencyKey(requestedIdem != null ? requestedIdem : UUID.randomUUID().toString());
            exec.setContextJson(toJson(ctx));
            exec.setStartedAt(Instant.now());
            exec = executionRepository.save(exec);

            List<WorkflowStep> steps = version.getSteps();
            for (WorkflowStep step : steps) {
                TaskExecution te = new TaskExecution();
                te.setExecution(exec);
                te.setStep(step);
                te.setStatus(TaskStatus.PENDING);
                te.setIdempotencyKey(exec.getExecutionKey() + ":" + step.getStepCode() + ":v" + version.getVersionNumber());
                RetryPolicy policy = step.getRetryPolicy() != null ? step.getRetryPolicy() : wf.getDefaultRetryPolicy();
                te.setMaxAttempts(policy != null ? policy.getMaxAttempts() : 3);
                te.setAssignedUser(step.getAssignedUser());
                te.setInputJson(toJson(ctx));
                taskExecutionRepository.save(te);
            }

            appendLog(exec, null, "INFO", "ENGINE",
                    "Started execution " + exec.getExecutionKey() + " for workflow '" + wf.getName()
                            + "' (v" + version.getVersionNumber() + ", trigger=" + triggerType + ")",
                    null);

            auditService.recordForActor(wf.getOrganization(), actor,
                    "EXECUTION_STARTED", "EXECUTION", exec.getExecutionKey(),
                    "Started workflow " + wf.getCode() + " v" + version.getVersionNumber(), null, null);
            return exec.getId();
        });

        if (executionId != null) {
            dispatchReadyTasks(executionId);
        }
        return executionId;
    }

    public void dispatchReadyTasks(Long executionId) {
        List<Long> readyAutoTaskIds = txTemplate.execute(status -> {
            WorkflowExecution exec = executionRepository.findById(executionId).orElse(null);
            if (exec == null) return List.of();
            if (exec.getStatus() == ExecutionStatus.CANCELLED
                    || exec.getStatus() == ExecutionStatus.COMPENSATED
                    || exec.getStatus() == ExecutionStatus.COMPENSATING
                    || exec.getStatus() == ExecutionStatus.COMPLETED) {
                return List.of();
            }

            List<TaskExecution> tasks = taskExecutionRepository.findByExecutionIdOrderByStepStepOrderAscIdAsc(executionId);
            Map<Long, TaskStatus> statusByStepId = new HashMap<>();
            for (TaskExecution t : tasks) {
                statusByStepId.put(t.getStep().getId(), t.getStatus());
            }

            List<Long> toSubmit = new ArrayList<>();
            boolean anyRunning = false;
            boolean anyWaitingManual = false;
            boolean anyFailedOrRetry = false;
            boolean allDone = true;

            for (TaskExecution te : tasks) {
                TaskStatus st = te.getStatus();
                if (st != TaskStatus.COMPLETED && st != TaskStatus.SKIPPED) {
                    allDone = false;
                }
                if (st == TaskStatus.RUNNING || st == TaskStatus.READY) {
                    anyRunning = true;
                } else if (st == TaskStatus.WAITING_MANUAL) {
                    anyWaitingManual = true;
                } else if (st == TaskStatus.FAILED || st == TaskStatus.RETRY_SCHEDULED) {
                    anyFailedOrRetry = true;
                } else if (st == TaskStatus.PENDING) {
                    boolean depsMet = te.getStep().getDependsOn().stream()
                            .allMatch(dep -> statusByStepId.get(dep.getId()) == TaskStatus.COMPLETED);
                    if (depsMet) {
                        if (te.getStep().getStepType() == StepType.MANUAL) {
                            te.setStatus(TaskStatus.WAITING_MANUAL);
                            te.setStartedAt(Instant.now());
                            taskExecutionRepository.save(te);
                            anyWaitingManual = true;
                            appendLog(exec, te, "INFO", "MANUAL",
                                    "Manual task '" + te.getStep().getName() + "' is ready and awaiting operator action.",
                                    null);
                            notifyManualTask(exec, te);
                        } else {
                            te.setStatus(TaskStatus.READY);
                            taskExecutionRepository.save(te);
                            toSubmit.add(te.getId());
                            anyRunning = true;
                        }
                    }
                }
            }

            if (allDone && !tasks.isEmpty()) {
                exec.setStatus(ExecutionStatus.COMPLETED);
                exec.setCompletedAt(Instant.now());
                exec.setDurationMs(exec.getStartedAt() != null
                        ? Duration.between(exec.getStartedAt(), exec.getCompletedAt()).toMillis() : 0L);
                exec.setErrorSummary(null);
                executionRepository.save(exec);
                appendLog(exec, null, "INFO", "ENGINE",
                        "Workflow execution " + exec.getExecutionKey() + " COMPLETED in " + exec.getDurationMs() + " ms.",
                        null);
                notificationService.notifyRoles(exec.getOrganization(),
                        List.of(RoleName.ADMIN, RoleName.WORKFLOW_MANAGER),
                        NotificationSeverity.SUCCESS, NotificationType.WORKFLOW_COMPLETED,
                        "Workflow Completed: " + exec.getWorkflow().getName(),
                        "Execution " + exec.getExecutionKey() + " finished all " + tasks.size() + " steps successfully.",
                        "/executions/" + exec.getId());
            } else if (!anyRunning && anyWaitingManual && !anyFailedOrRetry) {
                exec.setStatus(ExecutionStatus.WAITING_MANUAL);
                executionRepository.save(exec);
            } else if (anyRunning) {
                exec.setStatus(ExecutionStatus.RUNNING);
                executionRepository.save(exec);
            }

            return toSubmit;
        });

        if (readyAutoTaskIds == null || readyAutoTaskIds.isEmpty()) {
            return;
        }

        String parentCorrId = MDC.get("correlationId");
        for (Long taskId : readyAutoTaskIds) {
            taskExecutor.execute(() -> {
                if (parentCorrId != null) MDC.put("correlationId", parentCorrId);
                try {
                    runAutomaticTask(taskId, "INITIAL");
                } finally {
                    MDC.remove("correlationId");
                }
            });
        }
    }

    public void runAutomaticTask(Long taskId, String triggerSource) {
        record TaskRunPrep(Long executionId, String executionKey, String stepCode, String handlerKey,
                           String idempotencyKey, int attemptNumber, int maxAttempts,
                           Map<String, Object> context, boolean simulateFail, boolean autoCompensate) {}

        TaskRunPrep prep = txTemplate.execute(status -> {
            TaskExecution te = taskExecutionRepository.findById(taskId).orElse(null);
            if (te == null) return null;
            WorkflowExecution exec = te.getExecution();
            if (exec.getStatus() == ExecutionStatus.CANCELLED || te.getStatus() == TaskStatus.COMPLETED
                    || te.getStatus() == TaskStatus.CANCELLED || te.getStatus() == TaskStatus.RUNNING) {
                return null;
            }
            // Idempotency guard: if output receipt already exists & completed, skip re-execution
            int nextAttempt = te.getAttemptCount() + 1;
            te.setStatus(TaskStatus.RUNNING);
            te.setAttemptCount(nextAttempt);
            te.setNextRetryAt(null);
            if (te.getStartedAt() == null) {
                te.setStartedAt(Instant.now());
            }
            taskExecutionRepository.save(te);

            Map<String, Object> ctx = fromJson(exec.getContextJson());
            boolean simFail = false;
            Object simList = ctx.get("_simulateFailSteps");
            if (simList instanceof List<?> list && list.contains(te.getStep().getStepCode())) {
                // Only fail on automatic attempts if configured; manual retry succeeds to demonstrate recovery!
                if (!"MANUAL_RETRY".equals(triggerSource)) {
                    simFail = true;
                }
            }
            boolean autoComp = Boolean.TRUE.equals(ctx.get("_autoCompensate"));
            appendLog(exec, te, "INFO", "TASK",
                    "Executing step '" + te.getStep().getName() + "' (attempt " + nextAttempt + "/" + te.getMaxAttempts()
                            + ", source=" + triggerSource + ", idemKey=" + te.getIdempotencyKey() + ")", null);
            return new TaskRunPrep(exec.getId(), exec.getExecutionKey(), te.getStep().getStepCode(),
                    te.getStep().getHandlerKey(), te.getIdempotencyKey(), nextAttempt, te.getMaxAttempts(),
                    ctx, simFail, autoComp);
        });

        if (prep == null) return;

        Instant callStart = Instant.now();
        HandlerExecutionResult result = handlerRegistry.execute(
                prep.handlerKey(), prep.stepCode(), prep.idempotencyKey(),
                prep.context(), prep.attemptNumber(), prep.simulateFail());
        long callDurationMs = Duration.between(callStart, Instant.now()).toMillis();

        boolean shouldCompensate = Boolean.TRUE.equals(txTemplate.execute(status -> {
            TaskExecution te = taskExecutionRepository.findById(taskId).orElse(null);
            if (te == null) return false;
            WorkflowExecution exec = te.getExecution();

            if (result.success()) {
                te.setStatus(TaskStatus.COMPLETED);
                te.setCompletedAt(Instant.now());
                te.setDurationMs(callDurationMs);
                te.setOutputJson(toJson(result.output()));
                te.setErrorMessage(null);
                te.setFailureType(null);
                taskExecutionRepository.save(te);

                // Merge step receipt into execution context for downstream steps
                Map<String, Object> ctx = fromJson(exec.getContextJson());
                ctx.put("step_" + prep.stepCode(), result.output());
                exec.setContextJson(toJson(ctx));
                executionRepository.save(exec);

                if (prep.attemptNumber() > 1 || !"INITIAL".equals(triggerSource)) {
                    RetryAttempt ra = new RetryAttempt();
                    ra.setTaskExecution(te);
                    ra.setAttemptNumber(prep.attemptNumber());
                    ra.setStatus("SUCCEEDED");
                    ra.setTriggerSource(triggerSource);
                    ra.setDelayAppliedMs(0L);
                    retryAttemptRepository.save(ra);
                }

                appendLog(exec, te, "INFO", "TASK",
                        "Step '" + te.getStep().getName() + "' COMPLETED in " + callDurationMs + " ms.",
                        toJson(result.output()));
                return false;
            } else {
                RetryPolicy policy = te.getStep().getRetryPolicy() != null
                        ? te.getStep().getRetryPolicy() : exec.getWorkflow().getDefaultRetryPolicy();
                boolean canRetry = result.retryable() && prep.attemptNumber() < prep.maxAttempts();
                long delayMs = policy != null ? policy.calculateDelayMs(prep.attemptNumber()) : 2000L;
                // Cap live scheduler backoff demo delay cleanly so retries remain observable in-session
                long effectiveDelayMs = Math.min(delayMs, 30000L);

                RetryAttempt ra = new RetryAttempt();
                ra.setTaskExecution(te);
                ra.setAttemptNumber(prep.attemptNumber());
                ra.setStatus(canRetry ? "RETRY_SCHEDULED" : "FAILED");
                ra.setTriggerSource(triggerSource);
                ra.setDelayAppliedMs(canRetry ? effectiveDelayMs : 0L);
                ra.setErrorMessage(result.errorMessage());
                retryAttemptRepository.save(ra);

                te.setErrorMessage(result.errorMessage());
                te.setFailureType(result.failureType());
                te.setDurationMs(callDurationMs);
                te.setCompletedAt(Instant.now());

                if (canRetry) {
                    te.setStatus(TaskStatus.RETRY_SCHEDULED);
                    te.setNextRetryAt(Instant.now().plusMillis(effectiveDelayMs));
                    taskExecutionRepository.save(te);
                    appendLog(exec, te, "WARN", "RETRY",
                            "Step '" + te.getStep().getName() + "' failed (" + result.failureType()
                                    + "). Scheduled retry #" + (prep.attemptNumber() + 1)
                                    + " in " + effectiveDelayMs + " ms (exponential backoff).",
                            result.errorMessage());
                    return false;
                } else {
                    te.setStatus(TaskStatus.FAILED);
                    te.setNextRetryAt(null);
                    taskExecutionRepository.save(te);

                    exec.setStatus(prep.autoCompensate() ? ExecutionStatus.COMPENSATING : ExecutionStatus.FAILED);
                    if (!prep.autoCompensate()) {
                        exec.setCompletedAt(Instant.now());
                        exec.setDurationMs(exec.getStartedAt() != null
                                ? Duration.between(exec.getStartedAt(), exec.getCompletedAt()).toMillis() : 0L);
                    }
                    exec.setErrorSummary("Step '" + te.getStep().getName() + "' failed after "
                            + prep.attemptNumber() + " attempts: " + result.errorMessage());
                    executionRepository.save(exec);

                    appendLog(exec, te, "ERROR", "TASK",
                            "Step '" + te.getStep().getName() + "' permanently FAILED after "
                                    + prep.attemptNumber() + " attempts: " + result.errorMessage(),
                            null);

                    notificationService.notifyRoles(exec.getOrganization(),
                            List.of(RoleName.ADMIN, RoleName.WORKFLOW_MANAGER),
                            NotificationSeverity.ERROR, NotificationType.WORKFLOW_FAILED,
                            "Workflow Failed: " + exec.getWorkflow().getName(),
                            exec.getExecutionKey() + " failed at step '" + te.getStep().getName()
                                    + "' (" + result.failureType() + "). Manual retry or compensation available.",
                            "/executions/" + exec.getId());
                    return prep.autoCompensate();
                }
            }
        }));

        if (result.success()) {
            dispatchReadyTasks(prep.executionId());
        } else if (shouldCompensate) {
            compensateExecution(null, prep.executionId());
        }
    }

    public void completeManualTask(UserPrincipal actor, Long taskId, ManualTaskActionRequest req) {
        Long executionId = txTemplate.execute(status -> {
            TaskExecution te = taskExecutionRepository.findById(taskId)
                    .orElseThrow(() -> new ResourceNotFoundException("Task execution not found: " + taskId));
            WorkflowExecution exec = te.getExecution();
            SecurityUtils.assertOrgAccess(actor, exec.getOrganization().getId());
            if (te.getStep().getStepType() != StepType.MANUAL) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_MANUAL_TASK", "Only manual tasks can be completed by an operator.");
            }
            if (te.getStatus() != TaskStatus.WAITING_MANUAL) {
                throw new ApiException(HttpStatus.CONFLICT, "TASK_NOT_WAITING", "Task is not awaiting manual action. Status: " + te.getStatus());
            }

            Instant now = Instant.now();
            Map<String, Object> output = new LinkedHashMap<>();
            output.put("completedBy", actor.getEmail());
            output.put("completedAt", now.toString());
            if (req != null && req.notes() != null) output.put("notes", req.notes());
            if (req != null && req.outputData() != null) output.putAll(req.outputData());

            te.setStatus(TaskStatus.COMPLETED);
            te.setAttemptCount(te.getAttemptCount() + 1);
            te.setCompletedAt(now);
            te.setDurationMs(te.getStartedAt() != null ? Duration.between(te.getStartedAt(), now).toMillis() : 0L);
            te.setOutputJson(toJson(output));
            taskExecutionRepository.save(te);

            exec.setStatus(ExecutionStatus.RUNNING);
            executionRepository.save(exec);

            appendLog(exec, te, "INFO", "MANUAL",
                    "Manual task '" + te.getStep().getName() + "' APPROVED/COMPLETED by " + actor.getEmail()
                            + (req != null && req.notes() != null ? " — " + req.notes() : ""), null);

            auditService.recordForActor(exec.getOrganization(), actor,
                    "MANUAL_TASK_COMPLETED", "TASK_EXECUTION", String.valueOf(te.getId()),
                    "Completed manual task " + te.getStep().getStepCode() + " in " + exec.getExecutionKey(), null, null);
            return exec.getId();
        });

        if (executionId != null) {
            dispatchReadyTasks(executionId);
        }
    }

    public void failManualTask(UserPrincipal actor, Long taskId, ManualTaskActionRequest req) {
        txTemplate.executeWithoutResult(status -> {
            TaskExecution te = taskExecutionRepository.findById(taskId)
                    .orElseThrow(() -> new ResourceNotFoundException("Task execution not found: " + taskId));
            WorkflowExecution exec = te.getExecution();
            SecurityUtils.assertOrgAccess(actor, exec.getOrganization().getId());
            if (te.getStatus() != TaskStatus.WAITING_MANUAL) {
                throw new ApiException(HttpStatus.CONFLICT, "TASK_NOT_WAITING", "Task is not awaiting manual action.");
            }
            String reason = (req != null && req.failureReason() != null && !req.failureReason().isBlank())
                    ? req.failureReason() : "Rejected by operator " + actor.getEmail();
            Instant now = Instant.now();
            te.setStatus(TaskStatus.FAILED);
            te.setErrorMessage(reason);
            te.setFailureType("MANUAL_REJECTION");
            te.setCompletedAt(now);
            te.setDurationMs(te.getStartedAt() != null ? Duration.between(te.getStartedAt(), now).toMillis() : 0L);
            taskExecutionRepository.save(te);

            exec.setStatus(ExecutionStatus.FAILED);
            exec.setErrorSummary("Manual step '" + te.getStep().getName() + "' rejected: " + reason);
            exec.setCompletedAt(now);
            executionRepository.save(exec);

            appendLog(exec, te, "ERROR", "MANUAL",
                    "Manual task '" + te.getStep().getName() + "' REJECTED by " + actor.getEmail() + ": " + reason, null);
            notificationService.notifyRoles(exec.getOrganization(),
                    List.of(RoleName.ADMIN, RoleName.WORKFLOW_MANAGER),
                    NotificationSeverity.ERROR, NotificationType.WORKFLOW_FAILED,
                    "Manual Task Rejected: " + te.getStep().getName(),
                    exec.getExecutionKey() + " was rejected by " + actor.getEmail() + ": " + reason,
                    "/executions/" + exec.getId());
        });
    }

    public void manualRetryTask(UserPrincipal actor, Long taskId) {
        Long execId = txTemplate.execute(status -> {
            TaskExecution te = taskExecutionRepository.findById(taskId)
                    .orElseThrow(() -> new ResourceNotFoundException("Task execution not found: " + taskId));
            WorkflowExecution exec = te.getExecution();
            SecurityUtils.assertOrgAccess(actor, exec.getOrganization().getId());

            if (te.getStatus() != TaskStatus.FAILED && te.getStatus() != TaskStatus.RETRY_SCHEDULED) {
                throw new ApiException(HttpStatus.CONFLICT, "TASK_NOT_RETRYABLE",
                        "Only FAILED or RETRY_SCHEDULED tasks can be manually retried. Status: " + te.getStatus());
            }

            if (te.getStep().getStepType() == StepType.MANUAL) {
                te.setStatus(TaskStatus.WAITING_MANUAL);
                te.setErrorMessage(null);
                taskExecutionRepository.save(te);
                exec.setStatus(ExecutionStatus.WAITING_MANUAL);
                exec.setErrorSummary(null);
                executionRepository.save(exec);
                appendLog(exec, te, "INFO", "RETRY", "Manual task reopened by " + actor.getEmail(), null);
                return null;
            }

            // Allow one extra attempt if already at maxAttempts on explicit manual override
            if (te.getAttemptCount() >= te.getMaxAttempts()) {
                te.setMaxAttempts(te.getAttemptCount() + 1);
            }
            te.setStatus(TaskStatus.READY);
            te.setNextRetryAt(null);
            te.setErrorMessage(null);
            taskExecutionRepository.save(te);

            exec.setStatus(ExecutionStatus.RUNNING);
            exec.setErrorSummary(null);
            exec.setCompletedAt(null);
            executionRepository.save(exec);

            appendLog(exec, te, "INFO", "RETRY",
                    "Manual retry triggered for step '" + te.getStep().getName() + "' by " + actor.getEmail(), null);
            auditService.recordForActor(exec.getOrganization(), actor,
                    "MANUAL_RETRY_TRIGGERED", "TASK_EXECUTION", String.valueOf(te.getId()),
                    "Manually retried step " + te.getStep().getStepCode() + " in " + exec.getExecutionKey(), null, null);
            notificationService.notifyRoles(exec.getOrganization(),
                    List.of(RoleName.ADMIN, RoleName.WORKFLOW_MANAGER),
                    NotificationSeverity.INFO, NotificationType.RETRY_TRIGGERED,
                    "Manual Retry Triggered",
                    actor.getEmail() + " retried step '" + te.getStep().getName() + "' in " + exec.getExecutionKey(),
                    "/executions/" + exec.getId());
            return exec.getId();
        });

        if (execId != null) {
            taskExecutor.execute(() -> runAutomaticTask(taskId, "MANUAL_RETRY"));
        }
    }

    public void cancelExecution(UserPrincipal actor, Long executionId) {
        txTemplate.executeWithoutResult(status -> {
            WorkflowExecution exec = executionRepository.findById(executionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Execution not found: " + executionId));
            SecurityUtils.assertOrgAccess(actor, exec.getOrganization().getId());
            if (exec.getStatus() == ExecutionStatus.COMPLETED || exec.getStatus() == ExecutionStatus.COMPENSATED) {
                throw new ApiException(HttpStatus.CONFLICT, "CANNOT_CANCEL", "Completed or compensated executions cannot be cancelled.");
            }
            exec.setStatus(ExecutionStatus.CANCELLED);
            exec.setCompletedAt(Instant.now());
            exec.setDurationMs(exec.getStartedAt() != null
                    ? Duration.between(exec.getStartedAt(), exec.getCompletedAt()).toMillis() : 0L);
            executionRepository.save(exec);

            for (TaskExecution te : taskExecutionRepository.findByExecutionIdOrderByStepStepOrderAscIdAsc(executionId)) {
                if (te.getStatus() == TaskStatus.PENDING || te.getStatus() == TaskStatus.READY
                        || te.getStatus() == TaskStatus.RETRY_SCHEDULED || te.getStatus() == TaskStatus.WAITING_MANUAL) {
                    te.setStatus(TaskStatus.CANCELLED);
                    taskExecutionRepository.save(te);
                }
            }
            appendLog(exec, null, "WARN", "ENGINE",
                    "Execution cancelled by " + actor.getEmail(), null);
            auditService.recordForActor(exec.getOrganization(), actor,
                    "EXECUTION_CANCELLED", "EXECUTION", exec.getExecutionKey(),
                    "Cancelled execution " + exec.getExecutionKey(), null, null);
        });
    }

    public void compensateExecution(UserPrincipal actor, Long executionId) {
        txTemplate.executeWithoutResult(status -> {
            WorkflowExecution exec = executionRepository.findById(executionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Execution not found: " + executionId));
            if (actor != null) {
                SecurityUtils.assertOrgAccess(actor, exec.getOrganization().getId());
            }
            if (exec.getStatus() == ExecutionStatus.COMPENSATED) {
                return;
            }
            exec.setStatus(ExecutionStatus.COMPENSATING);
            executionRepository.save(exec);

            List<TaskExecution> tasks = new ArrayList<>(
                    taskExecutionRepository.findByExecutionIdOrderByStepStepOrderAscIdAsc(executionId));
            Collections.reverse(tasks); // Reverse topological order

            int compensatedCount = 0;
            for (TaskExecution te : tasks) {
                if (te.getStatus() == TaskStatus.COMPLETED && !te.isCompensated()) {
                    String output = handlerRegistry.compensate(
                            te.getStep().getCompensationAction(),
                            te.getStep().getStepCode(),
                            te.getIdempotencyKey());
                    te.setCompensated(true);
                    te.setCompensationOutput(output);
                    te.setStatus(TaskStatus.COMPENSATED);
                    taskExecutionRepository.save(te);
                    compensatedCount++;
                    appendLog(exec, te, "WARN", "COMPENSATION",
                            "Compensated step '" + te.getStep().getName() + "': " + output, null);
                } else if (te.getStatus() == TaskStatus.PENDING || te.getStatus() == TaskStatus.RETRY_SCHEDULED) {
                    te.setStatus(TaskStatus.SKIPPED);
                    taskExecutionRepository.save(te);
                }
            }

            exec.setStatus(ExecutionStatus.COMPENSATED);
            exec.setCompletedAt(Instant.now());
            executionRepository.save(exec);

            appendLog(exec, null, "WARN", "COMPENSATION",
                    "Saga compensation completed for " + compensatedCount + " completed step(s).", null);
            auditService.recordForActor(exec.getOrganization(), actor,
                    "EXECUTION_COMPENSATED", "EXECUTION", exec.getExecutionKey(),
                    "Executed reverse-order compensation on " + compensatedCount + " step(s)", null, null);
            notificationService.notifyRoles(exec.getOrganization(),
                    List.of(RoleName.ADMIN, RoleName.WORKFLOW_MANAGER),
                    NotificationSeverity.WARNING, NotificationType.WORKFLOW_COMPENSATED,
                    "Workflow Compensated: " + exec.getWorkflow().getName(),
                    "Reversed " + compensatedCount + " completed step(s) for execution " + exec.getExecutionKey(),
                    "/executions/" + exec.getId());
        });
    }

    private void notifyManualTask(WorkflowExecution exec, TaskExecution te) {
        if (te.getAssignedUser() != null) {
            notificationService.notifyUser(exec.getOrganization(), te.getAssignedUser(),
                    NotificationSeverity.INFO, NotificationType.MANUAL_TASK_ASSIGNED,
                    "Manual Task Assigned: " + te.getStep().getName(),
                    "Action required for execution " + exec.getExecutionKey() + " (" + exec.getWorkflow().getName() + ").",
                    "/failed-tasks?tab=manual");
        } else {
            notificationService.notifyRoles(exec.getOrganization(),
                    List.of(RoleName.OPERATOR, RoleName.WORKFLOW_MANAGER),
                    NotificationSeverity.INFO, NotificationType.MANUAL_TASK_ASSIGNED,
                    "Manual Task Ready: " + te.getStep().getName(),
                    "Unassigned manual task in " + exec.getExecutionKey() + " is ready to claim.",
                    "/failed-tasks?tab=manual");
        }
    }

    private void appendLog(WorkflowExecution exec, TaskExecution te, String level,
                           String category, String message, String metadata) {
        TaskLog entry = new TaskLog();
        entry.setExecution(exec);
        entry.setTaskExecution(te);
        entry.setLevel(level);
        entry.setCategory(category);
        entry.setMessage(message);
        entry.setMetadataJson(metadata);
        taskLogRepository.save(entry);
    }

    private String toJson(Object value) {
        if (value == null) return "{}";
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }

    private Map<String, Object> fromJson(String json) {
        if (json == null || json.isBlank()) return new LinkedHashMap<>();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }
}
