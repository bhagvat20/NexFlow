package com.nexflow.service;

import com.nexflow.domain.entity.*;
import com.nexflow.domain.enums.ExecutionStatus;
import com.nexflow.domain.enums.TaskStatus;
import com.nexflow.dto.ExecutionDtos.*;
import com.nexflow.dto.PageResponse;
import com.nexflow.exception.ResourceNotFoundException;
import com.nexflow.repository.RetryAttemptRepository;
import com.nexflow.repository.TaskExecutionRepository;
import com.nexflow.repository.TaskLogRepository;
import com.nexflow.repository.WorkflowExecutionRepository;
import com.nexflow.security.SecurityUtils;
import com.nexflow.security.UserPrincipal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ExecutionQueryService {

    private final WorkflowExecutionRepository executionRepository;
    private final TaskExecutionRepository taskExecutionRepository;
    private final RetryAttemptRepository retryAttemptRepository;
    private final TaskLogRepository taskLogRepository;

    public ExecutionQueryService(WorkflowExecutionRepository executionRepository,
                                 TaskExecutionRepository taskExecutionRepository,
                                 RetryAttemptRepository retryAttemptRepository,
                                 TaskLogRepository taskLogRepository) {
        this.executionRepository = executionRepository;
        this.taskExecutionRepository = taskExecutionRepository;
        this.retryAttemptRepository = retryAttemptRepository;
        this.taskLogRepository = taskLogRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<ExecutionSummaryDto> searchExecutions(UserPrincipal actor, Long workflowId,
                                                              ExecutionStatus status, String search, Pageable pageable) {
        Long orgId = SecurityUtils.getScopedOrgId(actor);
        String cleanSearch = (search == null || search.isBlank()) ? null : search.trim();
        Page<WorkflowExecution> page = executionRepository.searchExecutions(orgId, workflowId, status, cleanSearch, pageable);
        return PageResponse.from(page.map(this::toSummary));
    }

    @Transactional(readOnly = true)
    public ExecutionDetailDto getExecutionDetail(UserPrincipal actor, Long executionId) {
        WorkflowExecution exec = executionRepository.findById(executionId)
                .orElseThrow(() -> new ResourceNotFoundException("Execution not found: " + executionId));
        SecurityUtils.assertOrgAccess(actor, exec.getOrganization().getId());

        List<TaskExecutionDto> tasks = taskExecutionRepository
                .findByExecutionIdOrderByStepStepOrderAscIdAsc(executionId)
                .stream().map(this::toTaskDto).toList();

        List<TaskLogDto> logs = taskLogRepository
                .findByExecutionIdOrderByCreatedAtAscIdAsc(executionId)
                .stream().map(this::toLogDto).toList();

        return new ExecutionDetailDto(
                exec.getId(), exec.getExecutionKey(),
                exec.getWorkflow().getId(), exec.getWorkflow().getCode(), exec.getWorkflow().getName(),
                exec.getWorkflowVersion().getVersionNumber(),
                exec.getOrganization().getId(), exec.getOrganization().getName(),
                exec.getTriggerType(), exec.getStatus(),
                exec.getTriggeredBy() != null ? exec.getTriggeredBy().getEmail() : "scheduler@nexflow.io",
                exec.getIdempotencyKey(), exec.getContextJson(), exec.getErrorSummary(),
                exec.getStartedAt(), exec.getCompletedAt(), exec.getDurationMs(), exec.getCreatedAt(),
                tasks, logs
        );
    }

    @Transactional(readOnly = true)
    public PageResponse<TaskLogDto> getExecutionLogs(UserPrincipal actor, Long executionId,
                                                     String level, String search, Pageable pageable) {
        WorkflowExecution exec = executionRepository.findById(executionId)
                .orElseThrow(() -> new ResourceNotFoundException("Execution not found: " + executionId));
        SecurityUtils.assertOrgAccess(actor, exec.getOrganization().getId());
        String cleanLevel = (level == null || level.isBlank()) ? null : level.trim().toUpperCase();
        String cleanSearch = (search == null || search.isBlank()) ? null : search.trim();
        return PageResponse.from(taskLogRepository
                .searchExecutionLogs(executionId, cleanLevel, cleanSearch, pageable)
                .map(this::toLogDto));
    }

    @Transactional(readOnly = true)
    public PageResponse<TaskExecutionDto> getFailedTasks(UserPrincipal actor, Pageable pageable) {
        Long orgId = SecurityUtils.getScopedOrgId(actor);
        return PageResponse.from(taskExecutionRepository
                .findByOrgAndStatuses(orgId, List.of(TaskStatus.FAILED, TaskStatus.RETRY_SCHEDULED), pageable)
                .map(this::toTaskDto));
    }

    @Transactional(readOnly = true)
    public PageResponse<TaskExecutionDto> getPendingManualTasks(UserPrincipal actor, boolean onlyMine, Pageable pageable) {
        Long orgId = SecurityUtils.getScopedOrgId(actor);
        Long assignedFilter = onlyMine ? actor.getId() : null;
        return PageResponse.from(taskExecutionRepository
                .findPendingManualTasks(orgId, assignedFilter, pageable)
                .map(this::toTaskDto));
    }

    @Transactional(readOnly = true)
    public List<RetryAttemptDto> getTaskRetries(UserPrincipal actor, Long taskId) {
        TaskExecution te = taskExecutionRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task execution not found: " + taskId));
        SecurityUtils.assertOrgAccess(actor, te.getExecution().getOrganization().getId());
        return retryAttemptRepository.findByTaskExecutionIdOrderByAttemptNumberAscIdAsc(taskId).stream()
                .map(this::toRetryDto).toList();
    }

    private ExecutionSummaryDto toSummary(WorkflowExecution exec) {
        List<TaskExecution> tasks = taskExecutionRepository.findByExecutionIdOrderByStepStepOrderAscIdAsc(exec.getId());
        int total = tasks.size();
        int completed = (int) tasks.stream().filter(t -> t.getStatus() == TaskStatus.COMPLETED).count();
        int failed = (int) tasks.stream().filter(t -> t.getStatus() == TaskStatus.FAILED).count();
        return new ExecutionSummaryDto(
                exec.getId(), exec.getExecutionKey(),
                exec.getWorkflow().getId(), exec.getWorkflow().getCode(), exec.getWorkflow().getName(),
                exec.getWorkflowVersion().getVersionNumber(),
                exec.getOrganization().getId(), exec.getTriggerType(), exec.getStatus(),
                exec.getTriggeredBy() != null ? exec.getTriggeredBy().getEmail() : "scheduler@nexflow.io",
                exec.getIdempotencyKey(), exec.getErrorSummary(),
                total, completed, failed,
                exec.getStartedAt(), exec.getCompletedAt(), exec.getDurationMs(), exec.getCreatedAt()
        );
    }

    private TaskExecutionDto toTaskDto(TaskExecution t) {
        List<RetryAttemptDto> retries = retryAttemptRepository
                .findByTaskExecutionIdOrderByAttemptNumberAscIdAsc(t.getId())
                .stream().map(this::toRetryDto).toList();
        return new TaskExecutionDto(
                t.getId(), t.getExecution().getId(), t.getExecution().getExecutionKey(),
                t.getExecution().getWorkflow().getName(), t.getExecution().getWorkflow().getCode(),
                t.getStep().getId(), t.getStep().getStepCode(), t.getStep().getName(),
                t.getStep().getStepOrder(), t.getStep().getStepType(),
                t.getStep().getHandlerKey(), t.getStep().getCompensationAction(),
                t.getStep().getDependsOn().stream().map(WorkflowStep::getStepCode).sorted().toList(),
                t.getStatus(), t.getIdempotencyKey(), t.getAttemptCount(), t.getMaxAttempts(),
                t.getNextRetryAt(),
                t.getAssignedUser() != null ? t.getAssignedUser().getId() : null,
                t.getAssignedUser() != null ? t.getAssignedUser().getFullName() : null,
                t.getInputJson(), t.getOutputJson(), t.getErrorMessage(), t.getFailureType(),
                t.isCompensated(), t.getCompensationOutput(),
                t.getStartedAt(), t.getCompletedAt(), t.getDurationMs(), retries
        );
    }

    private RetryAttemptDto toRetryDto(RetryAttempt r) {
        return new RetryAttemptDto(
                r.getId(), r.getAttemptNumber(), r.getStatus(), r.getTriggerSource(),
                r.getDelayAppliedMs(), r.getErrorMessage(),
                r.getTriggeredBy() != null ? r.getTriggeredBy().getEmail() : "engine",
                r.getExecutedAt()
        );
    }

    private TaskLogDto toLogDto(TaskLog l) {
        return new TaskLogDto(
                l.getId(),
                l.getTaskExecution() != null ? l.getTaskExecution().getId() : null,
                l.getTaskExecution() != null ? l.getTaskExecution().getStep().getStepCode() : null,
                l.getLevel(), l.getCategory(), l.getMessage(), l.getMetadataJson(), l.getCreatedAt()
        );
    }
}
