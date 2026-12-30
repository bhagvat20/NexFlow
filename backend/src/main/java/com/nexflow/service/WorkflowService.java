package com.nexflow.service;

import com.nexflow.domain.entity.*;
import com.nexflow.domain.enums.WorkflowStatus;
import com.nexflow.domain.enums.WorkflowVersionStatus;
import com.nexflow.dto.PageResponse;
import com.nexflow.dto.WorkflowDtos.*;
import com.nexflow.engine.DagValidator;
import com.nexflow.engine.TaskHandlerRegistry;
import com.nexflow.exception.ApiException;
import com.nexflow.exception.ResourceNotFoundException;
import com.nexflow.repository.*;
import com.nexflow.security.SecurityUtils;
import com.nexflow.security.UserPrincipal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;

@Service
public class WorkflowService {

    private final WorkflowRepository workflowRepository;
    private final WorkflowVersionRepository versionRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final RetryPolicyRepository retryPolicyRepository;
    private final DagValidator dagValidator;
    private final TaskHandlerRegistry handlerRegistry;
    private final AuditService auditService;
    private final JdbcTemplate jdbcTemplate;

    public WorkflowService(WorkflowRepository workflowRepository,
                           WorkflowVersionRepository versionRepository,
                           OrganizationRepository organizationRepository,
                           UserRepository userRepository,
                           RetryPolicyRepository retryPolicyRepository,
                           DagValidator dagValidator,
                           TaskHandlerRegistry handlerRegistry,
                           AuditService auditService,
                           JdbcTemplate jdbcTemplate) {
        this.workflowRepository = workflowRepository;
        this.versionRepository = versionRepository;
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.retryPolicyRepository = retryPolicyRepository;
        this.dagValidator = dagValidator;
        this.handlerRegistry = handlerRegistry;
        this.auditService = auditService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public PageResponse<WorkflowSummaryDto> list(UserPrincipal actor, WorkflowStatus status, String category, String search, Pageable pageable) {
        Long orgId = SecurityUtils.getScopedOrgId(actor);
        String cleanCat = (category == null || category.isBlank()) ? null : category.trim();
        String cleanSearch = (search == null || search.isBlank()) ? null : search.trim();
        Page<Workflow> page = workflowRepository.searchWorkflows(orgId, status, cleanCat, cleanSearch, pageable);

        Map<Long, long[]> statsMap = loadWorkflowExecutionCounts(orgId);
        return PageResponse.from(page.map(w -> {
            long[] stats = statsMap.getOrDefault(w.getId(), new long[]{0L, 0L});
            int stepCount = versionRepository.findByWorkflowIdAndVersionNumber(w.getId(), w.getCurrentVersionNumber())
                    .map(v -> v.getSteps().size()).orElse(0);
            return new WorkflowSummaryDto(
                    w.getId(), w.getOrganization().getId(), w.getOrganization().getName(),
                    w.getCode(), w.getName(), w.getDescription(), w.getCategory(),
                    w.getStatus(), w.getCurrentVersionNumber(), stepCount,
                    w.getScheduleCron(), w.isScheduleEnabled(), w.getLastScheduledAt(),
                    w.getDefaultRetryPolicy() != null ? w.getDefaultRetryPolicy().getName() : null,
                    w.getUpdatedBy() != null ? w.getUpdatedBy().getEmail() : null,
                    w.getUpdatedAt(), stats[0], stats[1]
            );
        }));
    }

    @Transactional(readOnly = true)
    public WorkflowDetailDto getDetail(UserPrincipal actor, Long workflowId) {
        Workflow wf = getAuthorizedWorkflow(actor, workflowId);
        List<WorkflowVersion> versions = versionRepository.findByWorkflowIdOrderByVersionNumberDesc(wf.getId());
        List<WorkflowVersionDto> versionDtos = versions.stream().map(this::toVersionDto).toList();
        WorkflowVersionDto active = versionDtos.stream()
                .filter(v -> v.versionNumber() == wf.getCurrentVersionNumber())
                .findFirst()
                .orElse(versionDtos.isEmpty() ? null : versionDtos.get(0));

        return new WorkflowDetailDto(
                wf.getId(), wf.getOrganization().getId(), wf.getOrganization().getName(),
                wf.getCode(), wf.getName(), wf.getDescription(), wf.getCategory(),
                wf.getStatus(), wf.getCurrentVersionNumber(), wf.getScheduleCron(),
                wf.isScheduleEnabled(), wf.getLastScheduledAt(),
                wf.getDefaultRetryPolicy() != null ? wf.getDefaultRetryPolicy().getId() : null,
                wf.getDefaultRetryPolicy() != null ? wf.getDefaultRetryPolicy().getName() : null,
                wf.getCreatedBy() != null ? wf.getCreatedBy().getEmail() : null,
                wf.getUpdatedBy() != null ? wf.getUpdatedBy().getEmail() : null,
                wf.getCreatedAt(), wf.getUpdatedAt(), active, versionDtos
        );
    }

    @Transactional
    public WorkflowDetailDto create(UserPrincipal actor, CreateWorkflowRequest req) {
        Organization org = organizationRepository.findById(actor.getOrganizationId())
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
        String code = req.code().trim().toUpperCase();
        if (workflowRepository.existsByOrganizationIdAndCode(org.getId(), code)) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_CODE_EXISTS",
                    "Workflow code '" + code + "' already exists in your organization.");
        }

        ValidationResultDto validation = dagValidator.validate(req.steps(), handlerRegistry.registeredKeys());
        if (!validation.valid()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_WORKFLOW_DAG",
                    String.join(" ", validation.errors()));
        }

        User creator = userRepository.findById(actor.getId()).orElse(null);
        Workflow wf = new Workflow();
        wf.setOrganization(org);
        wf.setCode(code);
        wf.setName(req.name().trim());
        wf.setDescription(req.description());
        wf.setCategory(req.category() != null && !req.category().isBlank() ? req.category().trim() : "GENERAL");
        wf.setStatus(WorkflowStatus.DRAFT);
        wf.setCurrentVersionNumber(1);
        wf.setScheduleCron(blankToNull(req.scheduleCron()));
        wf.setScheduleEnabled(req.scheduleEnabled());
        wf.setDefaultRetryPolicy(resolveRetryPolicy(req.defaultRetryPolicyId()));
        wf.setCreatedBy(creator);
        wf.setUpdatedBy(creator);
        wf = workflowRepository.save(wf);

        createVersionWithSteps(wf, 1, WorkflowVersionStatus.DRAFT,
                req.changeNote() != null ? req.changeNote() : "Initial workflow definition", creator, req.steps());

        auditService.recordForActor(org, actor, "WORKFLOW_CREATED", "WORKFLOW", String.valueOf(wf.getId()),
                "Created workflow " + wf.getName() + " (" + wf.getCode() + ") v1", null, null);
        return getDetail(actor, wf.getId());
    }

    @Transactional
    public WorkflowDetailDto update(UserPrincipal actor, Long workflowId, UpdateWorkflowRequest req) {
        Workflow wf = getAuthorizedWorkflow(actor, workflowId);
        if (wf.getStatus() == WorkflowStatus.ARCHIVED) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_ARCHIVED", "Archived workflows cannot be modified.");
        }

        User updater = userRepository.findById(actor.getId()).orElse(null);
        wf.setName(req.name().trim());
        wf.setDescription(req.description());
        if (req.category() != null && !req.category().isBlank()) {
            wf.setCategory(req.category().trim());
        }
        wf.setScheduleCron(blankToNull(req.scheduleCron()));
        wf.setScheduleEnabled(req.scheduleEnabled());
        wf.setDefaultRetryPolicy(resolveRetryPolicy(req.defaultRetryPolicyId()));
        wf.setUpdatedBy(updater);

        if (req.steps() != null && !req.steps().isEmpty()) {
            ValidationResultDto validation = dagValidator.validate(req.steps(), handlerRegistry.registeredKeys());
            if (!validation.valid()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_WORKFLOW_DAG",
                        String.join(" ", validation.errors()));
            }
            WorkflowVersion latest = versionRepository.findTopByWorkflowIdOrderByVersionNumberDesc(wf.getId()).orElse(null);
            int nextVersion = (latest == null ? 0 : latest.getVersionNumber()) + 1;
            if (wf.getStatus() == WorkflowStatus.DRAFT && latest != null && latest.getStatus() == WorkflowVersionStatus.DRAFT) {
                // Update in-place while still DRAFT
                versionRepository.delete(latest);
                versionRepository.flush();
                createVersionWithSteps(wf, latest.getVersionNumber(), WorkflowVersionStatus.DRAFT,
                        req.changeNote() != null ? req.changeNote() : "Updated draft definition", updater, req.steps());
                wf.setCurrentVersionNumber(latest.getVersionNumber());
            } else {
                // Create immutable new version so in-flight executions stay pinned to prior version
                WorkflowVersionStatus newStatus = wf.getStatus() == WorkflowStatus.ACTIVE
                        ? WorkflowVersionStatus.PUBLISHED : WorkflowVersionStatus.DRAFT;
                if (newStatus == WorkflowVersionStatus.PUBLISHED && latest != null && latest.getStatus() == WorkflowVersionStatus.PUBLISHED) {
                    latest.setStatus(WorkflowVersionStatus.ARCHIVED);
                    versionRepository.save(latest);
                }
                createVersionWithSteps(wf, nextVersion, newStatus,
                        req.changeNote() != null ? req.changeNote() : "Updated workflow steps (v" + nextVersion + ")", updater, req.steps());
                wf.setCurrentVersionNumber(nextVersion);
            }
        }

        wf = workflowRepository.save(wf);
        auditService.recordForActor(wf.getOrganization(), actor, "WORKFLOW_UPDATED", "WORKFLOW",
                String.valueOf(wf.getId()), "Updated workflow " + wf.getName() + " (v" + wf.getCurrentVersionNumber() + ")",
                null, null);
        return getDetail(actor, wf.getId());
    }

    @Transactional(readOnly = true)
    public ValidationResultDto validateExisting(UserPrincipal actor, Long workflowId) {
        Workflow wf = getAuthorizedWorkflow(actor, workflowId);
        WorkflowVersion ver = versionRepository.findByWorkflowIdAndVersionNumber(wf.getId(), wf.getCurrentVersionNumber())
                .orElseThrow(() -> new ResourceNotFoundException("Workflow version not found"));
        List<StepDefinitionRequest> stepReqs = ver.getSteps().stream().map(s -> new StepDefinitionRequest(
                s.getStepCode(), s.getName(), s.getDescription(), s.getStepOrder(), s.getStepType(),
                s.getHandlerKey(), s.getCompensationAction(), s.getTimeoutSeconds(), s.getAssignedRole(),
                s.getAssignedUser() != null ? s.getAssignedUser().getId() : null,
                s.getRetryPolicy() != null ? s.getRetryPolicy().getId() : null,
                s.getConfigJson(),
                s.getDependsOn().stream().map(WorkflowStep::getStepCode).toList()
        )).toList();
        return dagValidator.validate(stepReqs, handlerRegistry.registeredKeys());
    }

    @Transactional(readOnly = true)
    public ValidationResultDto validateDefinition(List<StepDefinitionRequest> steps) {
        return dagValidator.validate(steps, handlerRegistry.registeredKeys());
    }

    @Transactional
    public WorkflowDetailDto activate(UserPrincipal actor, Long workflowId) {
        Workflow wf = getAuthorizedWorkflow(actor, workflowId);
        if (wf.getStatus() == WorkflowStatus.ARCHIVED) {
            throw new ApiException(HttpStatus.CONFLICT, "WORKFLOW_ARCHIVED", "Cannot activate an archived workflow.");
        }
        ValidationResultDto validation = validateExisting(actor, workflowId);
        if (!validation.valid()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WORKFLOW_VALIDATION_FAILED",
                    "Cannot activate invalid workflow: " + String.join(" ", validation.errors()));
        }
        WorkflowVersion ver = versionRepository.findByWorkflowIdAndVersionNumber(wf.getId(), wf.getCurrentVersionNumber())
                .orElseThrow(() -> new ResourceNotFoundException("Workflow version not found"));
        ver.setStatus(WorkflowVersionStatus.PUBLISHED);
        ver.setPublishedAt(Instant.now());
        versionRepository.save(ver);

        wf.setStatus(WorkflowStatus.ACTIVE);
        wf.setUpdatedBy(userRepository.findById(actor.getId()).orElse(null));
        workflowRepository.save(wf);

        auditService.recordForActor(wf.getOrganization(), actor, "WORKFLOW_ACTIVATED", "WORKFLOW",
                String.valueOf(wf.getId()), "Activated workflow " + wf.getCode() + " v" + wf.getCurrentVersionNumber(),
                null, null);
        return getDetail(actor, wf.getId());
    }

    @Transactional
    public WorkflowDetailDto deactivate(UserPrincipal actor, Long workflowId) {
        Workflow wf = getAuthorizedWorkflow(actor, workflowId);
        wf.setStatus(WorkflowStatus.INACTIVE);
        wf.setScheduleEnabled(false);
        wf.setUpdatedBy(userRepository.findById(actor.getId()).orElse(null));
        workflowRepository.save(wf);
        auditService.recordForActor(wf.getOrganization(), actor, "WORKFLOW_DEACTIVATED", "WORKFLOW",
                String.valueOf(wf.getId()), "Deactivated workflow " + wf.getCode(), null, null);
        return getDetail(actor, wf.getId());
    }

    @Transactional
    public WorkflowDetailDto archive(UserPrincipal actor, Long workflowId) {
        Workflow wf = getAuthorizedWorkflow(actor, workflowId);
        wf.setStatus(WorkflowStatus.ARCHIVED);
        wf.setScheduleEnabled(false);
        wf.setUpdatedBy(userRepository.findById(actor.getId()).orElse(null));
        workflowRepository.save(wf);
        auditService.recordForActor(wf.getOrganization(), actor, "WORKFLOW_ARCHIVED", "WORKFLOW",
                String.valueOf(wf.getId()), "Archived workflow " + wf.getCode(), null, null);
        return getDetail(actor, wf.getId());
    }

    @Transactional(readOnly = true)
    public List<WorkflowVersionDto> listVersions(UserPrincipal actor, Long workflowId) {
        Workflow wf = getAuthorizedWorkflow(actor, workflowId);
        return versionRepository.findByWorkflowIdOrderByVersionNumberDesc(wf.getId())
                .stream().map(this::toVersionDto).toList();
    }

    @Transactional(readOnly = true)
    public List<HandlerInfoDto> listHandlers() {
        return handlerRegistry.listHandlers();
    }

    public Workflow getAuthorizedWorkflow(UserPrincipal actor, Long workflowId) {
        Workflow wf = workflowRepository.findById(workflowId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow not found: " + workflowId));
        SecurityUtils.assertOrgAccess(actor, wf.getOrganization().getId());
        return wf;
    }

    private WorkflowVersion createVersionWithSteps(Workflow wf, int versionNumber, WorkflowVersionStatus status,
                                                   String changeNote, User creator, List<StepDefinitionRequest> stepReqs) {
        WorkflowVersion ver = new WorkflowVersion();
        ver.setWorkflow(wf);
        ver.setVersionNumber(versionNumber);
        ver.setStatus(status);
        ver.setChangeNote(changeNote);
        ver.setCreatedBy(creator);
        ver.setDefinitionChecksum(computeChecksum(stepReqs));
        if (status == WorkflowVersionStatus.PUBLISHED) {
            ver.setPublishedAt(Instant.now());
        }

        Map<String, WorkflowStep> savedByCode = new LinkedHashMap<>();
        for (StepDefinitionRequest sr : stepReqs) {
            WorkflowStep step = new WorkflowStep();
            step.setWorkflowVersion(ver);
            step.setStepCode(sr.stepCode());
            step.setName(sr.name().trim());
            step.setDescription(sr.description());
            step.setStepOrder(sr.stepOrder());
            step.setStepType(sr.stepType());
            step.setHandlerKey(blankToNull(sr.handlerKey()));
            step.setCompensationAction(blankToNull(sr.compensationAction()));
            step.setTimeoutSeconds(sr.timeoutSeconds() > 0 ? sr.timeoutSeconds() : 60);
            step.setAssignedRole(blankToNull(sr.assignedRole()));
            step.setAssignedUser(sr.assignedUserId() != null ? userRepository.findById(sr.assignedUserId()).orElse(null) : null);
            step.setRetryPolicy(resolveRetryPolicy(sr.retryPolicyId()));
            step.setConfigJson(sr.configJson());
            ver.getSteps().add(step);
            savedByCode.put(sr.stepCode(), step);
        }

        for (StepDefinitionRequest sr : stepReqs) {
            if (sr.dependsOnStepCodes() == null) continue;
            WorkflowStep step = savedByCode.get(sr.stepCode());
            for (String depCode : sr.dependsOnStepCodes()) {
                WorkflowStep dep = savedByCode.get(depCode);
                if (dep != null) {
                    step.getDependsOn().add(dep);
                }
            }
        }
        return versionRepository.save(ver);
    }

    private WorkflowVersionDto toVersionDto(WorkflowVersion v) {
        List<StepDto> stepDtos = v.getSteps().stream().map(s -> new StepDto(
                s.getId(), s.getStepCode(), s.getName(), s.getDescription(), s.getStepOrder(),
                s.getStepType(), s.getHandlerKey(), s.getCompensationAction(), s.getTimeoutSeconds(),
                s.getAssignedRole(),
                s.getAssignedUser() != null ? s.getAssignedUser().getId() : null,
                s.getAssignedUser() != null ? s.getAssignedUser().getFullName() : null,
                s.getRetryPolicy() != null ? s.getRetryPolicy().getId() : null,
                s.getRetryPolicy() != null ? s.getRetryPolicy().getName() : null,
                s.getConfigJson(),
                s.getDependsOn().stream().map(WorkflowStep::getStepCode).sorted().toList()
        )).toList();
        return new WorkflowVersionDto(
                v.getId(), v.getVersionNumber(), v.getStatus(), v.getChangeNote(),
                v.getDefinitionChecksum(),
                v.getCreatedBy() != null ? v.getCreatedBy().getEmail() : null,
                v.getPublishedAt(), v.getCreatedAt(), stepDtos
        );
    }

    private RetryPolicy resolveRetryPolicy(Long id) {
        if (id == null) return null;
        return retryPolicyRepository.findById(id).orElse(null);
    }

    private String blankToNull(String val) {
        return (val == null || val.isBlank()) ? null : val.trim();
    }

    private String computeChecksum(List<StepDefinitionRequest> steps) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            StringBuilder sb = new StringBuilder();
            steps.stream().sorted(Comparator.comparing(StepDefinitionRequest::stepCode)).forEach(s -> {
                sb.append(s.stepCode()).append('|').append(s.stepType()).append('|')
                        .append(s.handlerKey()).append('|').append(s.dependsOnStepCodes()).append(';');
            });
            return HexFormat.of().formatHex(md.digest(sb.toString().getBytes(StandardCharsets.UTF_8))).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            return "checksum-na";
        }
    }

    private Map<Long, long[]> loadWorkflowExecutionCounts(Long orgId) {
        String sql = orgId == null
                ? "SELECT workflow_id, COUNT(*) AS total, SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END) AS failed FROM workflow_executions GROUP BY workflow_id"
                : "SELECT workflow_id, COUNT(*) AS total, SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END) AS failed FROM workflow_executions WHERE organization_id = ? GROUP BY workflow_id";
        Map<Long, long[]> map = new HashMap<>();
        if (orgId == null) {
            jdbcTemplate.query(sql, rs -> {
                map.put(rs.getLong("workflow_id"), new long[]{rs.getLong("total"), rs.getLong("failed")});
            });
        } else {
            jdbcTemplate.query(sql, rs -> {
                map.put(rs.getLong("workflow_id"), new long[]{rs.getLong("total"), rs.getLong("failed")});
            }, orgId);
        }
        return map;
    }
}
