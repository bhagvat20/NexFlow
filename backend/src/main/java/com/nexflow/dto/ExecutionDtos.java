package com.nexflow.dto;

import com.nexflow.domain.enums.*;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public class ExecutionDtos {

    public record ExecuteWorkflowRequest(
            String idempotencyKey,
            Map<String, Object> payload,
            Integer versionNumber,
            List<String> simulateFailSteps,
            boolean autoCompensateOnFailure
    ) {}

    public record ManualTaskActionRequest(
            @Size(max = 2000) String notes,
            Map<String, Object> outputData,
            String failureReason
    ) {}

    public record RetryAttemptDto(
            Long id,
            int attemptNumber,
            String status,
            String triggerSource,
            long delayAppliedMs,
            String errorMessage,
            String triggeredByEmail,
            Instant executedAt
    ) {}

    public record TaskExecutionDto(
            Long id,
            Long executionId,
            String executionKey,
            String workflowName,
            String workflowCode,
            Long stepId,
            String stepCode,
            String stepName,
            int stepOrder,
            StepType stepType,
            String handlerKey,
            String compensationAction,
            List<String> dependsOnStepCodes,
            TaskStatus status,
            String idempotencyKey,
            int attemptCount,
            int maxAttempts,
            Instant nextRetryAt,
            Long assignedUserId,
            String assignedUserName,
            String inputJson,
            String outputJson,
            String errorMessage,
            String failureType,
            boolean compensated,
            String compensationOutput,
            Instant startedAt,
            Instant completedAt,
            Long durationMs,
            List<RetryAttemptDto> retryAttempts
    ) {}

    public record TaskLogDto(
            Long id,
            Long taskExecutionId,
            String stepCode,
            String level,
            String category,
            String message,
            String metadataJson,
            Instant createdAt
    ) {}

    public record ExecutionSummaryDto(
            Long id,
            String executionKey,
            Long workflowId,
            String workflowCode,
            String workflowName,
            int versionNumber,
            Long organizationId,
            TriggerType triggerType,
            ExecutionStatus status,
            String triggeredByEmail,
            String idempotencyKey,
            String errorSummary,
            int totalTasks,
            int completedTasks,
            int failedTasks,
            Instant startedAt,
            Instant completedAt,
            Long durationMs,
            Instant createdAt
    ) {}

    public record ExecutionDetailDto(
            Long id,
            String executionKey,
            Long workflowId,
            String workflowCode,
            String workflowName,
            int versionNumber,
            Long organizationId,
            String organizationName,
            TriggerType triggerType,
            ExecutionStatus status,
            String triggeredByEmail,
            String idempotencyKey,
            String contextJson,
            String errorSummary,
            Instant startedAt,
            Instant completedAt,
            Long durationMs,
            Instant createdAt,
            List<TaskExecutionDto> tasks,
            List<TaskLogDto> logs
    ) {}

    public record AuditLogDto(
            Long id,
            Long organizationId,
            Long actorUserId,
            String actorEmail,
            String action,
            String entityType,
            String entityId,
            String summary,
            String beforeJson,
            String afterJson,
            String ipAddress,
            Instant createdAt
    ) {}

    public record NotificationDto(
            Long id,
            NotificationSeverity severity,
            NotificationType type,
            String title,
            String message,
            String linkPath,
            boolean read,
            Instant readAt,
            Instant createdAt
    ) {}
}
