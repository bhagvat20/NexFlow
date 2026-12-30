package com.nexflow.controller;

import com.nexflow.domain.enums.ExecutionStatus;
import com.nexflow.dto.ExecutionDtos.*;
import com.nexflow.dto.PageResponse;
import com.nexflow.engine.WorkflowExecutionEngine;
import com.nexflow.security.SecurityUtils;
import com.nexflow.security.UserPrincipal;
import com.nexflow.service.ExecutionQueryService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class ExecutionController {

    private final ExecutionQueryService queryService;
    private final WorkflowExecutionEngine engine;

    public ExecutionController(ExecutionQueryService queryService, WorkflowExecutionEngine engine) {
        this.queryService = queryService;
        this.engine = engine;
    }

    @GetMapping("/executions")
    public ResponseEntity<PageResponse<ExecutionSummaryDto>> listExecutions(
            @RequestParam(required = false) Long workflowId,
            @RequestParam(required = false) ExecutionStatus status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        PageRequest pageable = PageRequest.of(page, Math.min(size, 100), Sort.by("createdAt").descending());
        return ResponseEntity.ok(queryService.searchExecutions(
                SecurityUtils.getCurrentUser(), workflowId, status, search, pageable));
    }

    @GetMapping("/executions/{id}")
    public ResponseEntity<ExecutionDetailDto> getExecution(@PathVariable Long id) {
        return ResponseEntity.ok(queryService.getExecutionDetail(SecurityUtils.getCurrentUser(), id));
    }

    @GetMapping("/executions/{id}/logs")
    public ResponseEntity<PageResponse<TaskLogDto>> getLogs(
            @PathVariable Long id,
            @RequestParam(required = false) String level,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(queryService.getExecutionLogs(
                SecurityUtils.getCurrentUser(), id, level, search, PageRequest.of(page, Math.min(size, 200))));
    }

    @PostMapping("/executions/{id}/cancel")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'WORKFLOW_MANAGER')")
    public ResponseEntity<ExecutionDetailDto> cancel(@PathVariable Long id) {
        UserPrincipal actor = SecurityUtils.getCurrentUser();
        engine.cancelExecution(actor, id);
        return ResponseEntity.ok(queryService.getExecutionDetail(actor, id));
    }

    @PostMapping("/executions/{id}/compensate")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'WORKFLOW_MANAGER')")
    public ResponseEntity<ExecutionDetailDto> compensate(@PathVariable Long id) {
        UserPrincipal actor = SecurityUtils.getCurrentUser();
        engine.compensateExecution(actor, id);
        return ResponseEntity.ok(queryService.getExecutionDetail(actor, id));
    }

    @GetMapping("/tasks/failed")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'WORKFLOW_MANAGER')")
    public ResponseEntity<PageResponse<TaskExecutionDto>> listFailedTasks(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(queryService.getFailedTasks(
                SecurityUtils.getCurrentUser(), PageRequest.of(page, Math.min(size, 100))));
    }

    @GetMapping("/tasks/manual")
    public ResponseEntity<PageResponse<TaskExecutionDto>> listManualTasks(
            @RequestParam(defaultValue = "false") boolean onlyMine,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(queryService.getPendingManualTasks(
                SecurityUtils.getCurrentUser(), onlyMine, PageRequest.of(page, Math.min(size, 100))));
    }

    @PostMapping("/tasks/{taskId}/retry")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'WORKFLOW_MANAGER')")
    public ResponseEntity<Map<String, String>> retryTask(@PathVariable Long taskId) {
        engine.manualRetryTask(SecurityUtils.getCurrentUser(), taskId);
        return ResponseEntity.accepted().body(Map.of("message", "Manual retry dispatched"));
    }

    @PostMapping("/tasks/{taskId}/complete")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'WORKFLOW_MANAGER', 'OPERATOR')")
    public ResponseEntity<Map<String, String>> completeManualTask(@PathVariable Long taskId,
                                                                  @Valid @RequestBody(required = false) ManualTaskActionRequest req) {
        engine.completeManualTask(SecurityUtils.getCurrentUser(), taskId, req);
        return ResponseEntity.ok(Map.of("message", "Manual task completed"));
    }

    @PostMapping("/tasks/{taskId}/fail")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'WORKFLOW_MANAGER', 'OPERATOR')")
    public ResponseEntity<Map<String, String>> failManualTask(@PathVariable Long taskId,
                                                              @Valid @RequestBody(required = false) ManualTaskActionRequest req) {
        engine.failManualTask(SecurityUtils.getCurrentUser(), taskId, req);
        return ResponseEntity.ok(Map.of("message", "Manual task marked as failed"));
    }

    @GetMapping("/tasks/{taskId}/retries")
    public ResponseEntity<List<RetryAttemptDto>> getTaskRetries(@PathVariable Long taskId) {
        return ResponseEntity.ok(queryService.getTaskRetries(SecurityUtils.getCurrentUser(), taskId));
    }
}
