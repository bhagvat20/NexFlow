package com.nexflow.controller;

import com.nexflow.dto.DashboardDtos.*;
import com.nexflow.security.SecurityUtils;
import com.nexflow.service.DashboardAnalyticsService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class DashboardController {

    private final DashboardAnalyticsService analyticsService;

    public DashboardController(DashboardAnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/dashboard/summary")
    public ResponseEntity<DashboardSummaryDto> summary() {
        return ResponseEntity.ok(analyticsService.getSummary(SecurityUtils.getCurrentUser()));
    }

    @GetMapping("/dashboard/charts")
    public ResponseEntity<DashboardChartsDto> charts() {
        return ResponseEntity.ok(analyticsService.getCharts(SecurityUtils.getCurrentUser()));
    }

    @GetMapping("/reports/step-performance")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'WORKFLOW_MANAGER')")
    public ResponseEntity<List<StepPerformanceDto>> stepPerformance() {
        return ResponseEntity.ok(analyticsService.getStepPerformance(SecurityUtils.getCurrentUser()));
    }

    @GetMapping("/reports/failures")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'WORKFLOW_MANAGER')")
    public ResponseEntity<List<FailureHotspotDto>> failures() {
        return ResponseEntity.ok(analyticsService.getFailureHotspots(SecurityUtils.getCurrentUser()));
    }

    @GetMapping("/reports/export")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'WORKFLOW_MANAGER')")
    public ResponseEntity<String> exportCsv() {
        String csv = analyticsService.exportExecutionsCsv(SecurityUtils.getCurrentUser());
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=nexflow-executions-report.csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(csv);
    }
}
