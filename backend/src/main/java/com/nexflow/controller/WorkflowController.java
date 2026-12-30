package com.nexflow.controller;

import com.nexflow.domain.enums.TriggerType;
import com.nexflow.domain.enums.WorkflowStatus;
import com.nexflow.dto.ExecutionDtos.ExecuteWorkflowRequest;
import com.nexflow.dto.ExecutionDtos.ExecutionDetailDto;
import com.nexflow.dto.PageResponse;
import com.nexflow.dto.WorkflowDtos.*;
import com.nexflow.engine.WorkflowExecutionEngine;
import com.nexflow.security.SecurityUtils;
import com.nexflow.security.UserPrincipal;
import com.nexflow.service.ExecutionQueryService;
import com.nexflow.service.WorkflowService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/workflows")
public class WorkflowController {

    private final WorkflowService workflowService;
    private final WorkflowExecutionEngine executionEngine;
    private final ExecutionQueryService executionQueryService;

    public WorkflowController(WorkflowService workflowService,
                              WorkflowExecutionEngine executionEngine,
                              ExecutionQueryService executionQueryService) {
        this.workflowService = workflowService;
        this.executionEngine = executionEngine;
        this.executionQueryService = executionQueryService;
    }

    @GetMapping
    public ResponseEntity<PageResponse<WorkflowSummaryDto>> list(
            @RequestParam(required = false) WorkflowStatus status,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        PageRequest pageable = PageRequest.of(page, Math.min(size, 100), Sort.by("updatedAt").descending());
        return ResponseEntity.ok(workflowService.list(SecurityUtils.getCurrentUser(), status, category, search, pageable));
    }

    @GetMapping("/handlers")
    public ResponseEntity<List<HandlerInfoDto>> listHandlers() {
        return ResponseEntity.ok(workflowService.listHandlers());
    }

    @PostMapping("/validate-definition")
    public ResponseEntity<ValidationResultDto> validateDefinition(@RequestBody List<StepDefinitionRequest> steps) {
        return ResponseEntity.ok(workflowService.validateDefinition(steps));
    }

    @GetMapping("/{id}")
    public ResponseEntity<WorkflowDetailDto> getDetail(@PathVariable Long id) {
        return ResponseEntity.ok(workflowService.getDetail(SecurityUtils.getCurrentUser(), id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<WorkflowDetailDto> create(@Valid @RequestBody CreateWorkflowRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(workflowService.create(SecurityUtils.getCurrentUser(), req));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<WorkflowDetailDto> update(@PathVariable Long id,
                                                    @Valid @RequestBody UpdateWorkflowRequest req) {
        return ResponseEntity.ok(workflowService.update(SecurityUtils.getCurrentUser(), id, req));
    }

    @PostMapping("/{id}/validate")
    public ResponseEntity<ValidationResultDto> validate(@PathVariable Long id) {
        return ResponseEntity.ok(workflowService.validateExisting(SecurityUtils.getCurrentUser(), id));
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<WorkflowDetailDto> activate(@PathVariable Long id) {
        return ResponseEntity.ok(workflowService.activate(SecurityUtils.getCurrentUser(), id));
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<WorkflowDetailDto> deactivate(@PathVariable Long id) {
        return ResponseEntity.ok(workflowService.deactivate(SecurityUtils.getCurrentUser(), id));
    }

    @PostMapping("/{id}/archive")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<WorkflowDetailDto> archive(@PathVariable Long id) {
        return ResponseEntity.ok(workflowService.archive(SecurityUtils.getCurrentUser(), id));
    }

    @GetMapping("/{id}/versions")
    public ResponseEntity<List<WorkflowVersionDto>> versions(@PathVariable Long id) {
        return ResponseEntity.ok(workflowService.listVersions(SecurityUtils.getCurrentUser(), id));
    }

    @PostMapping("/{id}/execute")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'WORKFLOW_MANAGER')")
    public ResponseEntity<ExecutionDetailDto> execute(@PathVariable Long id,
                                                      @RequestHeader(value = "Idempotency-Key", required = false) String headerIdem,
                                                      @RequestBody(required = false) ExecuteWorkflowRequest req) {
        UserPrincipal actor = SecurityUtils.getCurrentUser();
        ExecuteWorkflowRequest effective = req;
        if ((req == null || req.idempotencyKey() == null || req.idempotencyKey().isBlank())
                && headerIdem != null && !headerIdem.isBlank()) {
            effective = new ExecuteWorkflowRequest(
                    headerIdem,
                    req != null ? req.payload() : null,
                    req != null ? req.versionNumber() : null,
                    req != null ? req.simulateFailSteps() : null,
                    req != null && req.autoCompensateOnFailure()
            );
        }
        Long execId = executionEngine.startExecution(actor, id, effective, TriggerType.MANUAL);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(executionQueryService.getExecutionDetail(actor, execId));
    }
}
