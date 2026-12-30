package com.nexflow.dto;

import java.util.List;

public class DashboardDtos {

    public record DashboardSummaryDto(
            long totalWorkflows,
            long activeWorkflows,
            long totalExecutions,
            long runningExecutions,
            long waitingManualExecutions,
            long successfulExecutions,
            long failedExecutions,
            long compensatedExecutions,
            long pendingTasks,
            long totalRetries,
            double successRatePercent,
            double avgDurationMs
    ) {}

    public record TimeSeriesPointDto(
            String date,
            long completed,
            long failed,
            long total
    ) {}

    public record StatusBreakdownDto(
            String status,
            long count
    ) {}

    public record StepPerformanceDto(
            String stepName,
            String handlerKey,
            long totalRuns,
            long failedRuns,
            double avgDurationMs,
            long totalRetries
    ) {}

    public record FailureHotspotDto(
            String workflowCode,
            String workflowName,
            String stepCode,
            String stepName,
            String failureType,
            long failureCount,
            String lastError
    ) {}

    public record DashboardChartsDto(
            List<TimeSeriesPointDto> dailyTrend,
            List<StatusBreakdownDto> statusBreakdown,
            List<StepPerformanceDto> stepPerformance
    ) {}
}
