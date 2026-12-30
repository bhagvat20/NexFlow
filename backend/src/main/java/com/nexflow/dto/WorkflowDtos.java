package com.nexflow.dto;

import com.nexflow.domain.enums.StepType;
import com.nexflow.domain.enums.WorkflowStatus;
import com.nexflow.domain.enums.WorkflowVersionStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public class WorkflowDtos {

    public record StepDefinitionRequest(
            @NotBlank @Pattern(regexp = "^[A-Z0-9_]{2,80}$", message = "stepCode must be UPPER_SNAKE_CASE")
            String stepCode,
            @NotBlank @Size(max = 160) String name,
            @Size(max = 500) String description,
            @Min(1) int stepOrder,
            @NotNull StepType stepType,
            @Size(max = 80) String handlerKey,
            @Size(max = 80) String compensationAction,
            @Min(5) @Max(3600) int timeoutSeconds,
            @Size(max = 50) String assignedRole,
            Long assignedUserId,
            Long retryPolicyId,
            String configJson,
            List<String> dependsOnStepCodes
    ) {}

    public record CreateWorkflowRequest(
            @NotBlank @Pattern(regexp = "^[A-Z0-9_-]{3,80}$", message = "code must be uppercase alphanumeric with - or _")
            String code,
            @NotBlank @Size(max = 160) String name,
            @Size(max = 1000) String description,
            @Size(max = 80) String category,
            String scheduleCron,
            boolean scheduleEnabled,
            Long defaultRetryPolicyId,
            String changeNote,
            @NotEmpty @Valid List<StepDefinitionRequest> steps
    ) {}

    public record UpdateWorkflowRequest(
            @NotBlank @Size(max = 160) String name,
            @Size(max = 1000) String description,
            @Size(max = 80) String category,
            String scheduleCron,
            boolean scheduleEnabled,
            Long defaultRetryPolicyId,
            String changeNote,
            @Valid List<StepDefinitionRequest> steps
    ) {}

    public record StepDto(
            Long id,
            String stepCode,
            String name,
            String description,
            int stepOrder,
            StepType stepType,
            String handlerKey,
            String compensationAction,
            int timeoutSeconds,
            String assignedRole,
            Long assignedUserId,
            String assignedUserName,
            Long retryPolicyId,
            String retryPolicyName,
            String configJson,
            List<String> dependsOnStepCodes
    ) {}

    public record WorkflowVersionDto(
            Long id,
            int versionNumber,
            WorkflowVersionStatus status,
            String changeNote,
            String definitionChecksum,
            String createdByEmail,
            Instant publishedAt,
            Instant createdAt,
            List<StepDto> steps
    ) {}

    public record WorkflowSummaryDto(
            Long id,
            Long organizationId,
            String organizationName,
            String code,
            String name,
            String description,
            String category,
            WorkflowStatus status,
            int currentVersionNumber,
            int stepCount,
            String scheduleCron,
            boolean scheduleEnabled,
            Instant lastScheduledAt,
            String defaultRetryPolicyName,
            String updatedByEmail,
            Instant updatedAt,
            long executionCount,
            long failedCount
    ) {}

    public record WorkflowDetailDto(
            Long id,
            Long organizationId,
            String organizationName,
            String code,
            String name,
            String description,
            String category,
            WorkflowStatus status,
            int currentVersionNumber,
            String scheduleCron,
            boolean scheduleEnabled,
            Instant lastScheduledAt,
            Long defaultRetryPolicyId,
            String defaultRetryPolicyName,
            String createdByEmail,
            String updatedByEmail,
            Instant createdAt,
            Instant updatedAt,
            WorkflowVersionDto activeVersion,
            List<WorkflowVersionDto> versions
    ) {}

    public record ValidationResultDto(
            boolean valid,
            List<String> errors,
            List<String> warnings,
            List<String> topologicalOrder,
            List<List<String>> executionStages
    ) {}

    public record HandlerInfoDto(
            String handlerKey,
            String label,
            String category,
            String description,
            String defaultCompensationAction
    ) {}
}
