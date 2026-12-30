package com.nexflow.service;

import com.nexflow.domain.enums.ExecutionStatus;
import com.nexflow.domain.enums.TaskStatus;
import com.nexflow.domain.enums.WorkflowStatus;
import com.nexflow.dto.DashboardDtos.*;
import com.nexflow.repository.*;
import com.nexflow.security.SecurityUtils;
import com.nexflow.security.UserPrincipal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

@Service
public class DashboardAnalyticsService {

    private final WorkflowRepository workflowRepository;
    private final WorkflowExecutionRepository executionRepository;
    private final TaskExecutionRepository taskExecutionRepository;
    private final RetryAttemptRepository retryAttemptRepository;
    private final JdbcTemplate jdbcTemplate;

    public DashboardAnalyticsService(WorkflowRepository workflowRepository,
                                     WorkflowExecutionRepository executionRepository,
                                     TaskExecutionRepository taskExecutionRepository,
                                     RetryAttemptRepository retryAttemptRepository,
                                     JdbcTemplate jdbcTemplate) {
        this.workflowRepository = workflowRepository;
        this.executionRepository = executionRepository;
        this.taskExecutionRepository = taskExecutionRepository;
        this.retryAttemptRepository = retryAttemptRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public DashboardSummaryDto getSummary(UserPrincipal actor) {
        Long orgId = SecurityUtils.getScopedOrgId(actor);

        long totalWf = orgId == null ? workflowRepository.count() : workflowRepository.countByOrganizationId(orgId);
        long activeWf = orgId == null ? workflowRepository.countByStatus(WorkflowStatus.ACTIVE)
                : workflowRepository.countByOrganizationIdAndStatus(orgId, WorkflowStatus.ACTIVE);

        long running = countExec(orgId, ExecutionStatus.RUNNING);
        long waitingManual = countExec(orgId, ExecutionStatus.WAITING_MANUAL);
        long completed = countExec(orgId, ExecutionStatus.COMPLETED);
        long failed = countExec(orgId, ExecutionStatus.FAILED);
        long compensated = countExec(orgId, ExecutionStatus.COMPENSATED);
        long totalExec = queryTotalExecutions(orgId);

        long pendingTasks = orgId == null
                ? taskExecutionRepository.countByStatusIn(List.of(TaskStatus.PENDING, TaskStatus.READY, TaskStatus.WAITING_MANUAL, TaskStatus.RETRY_SCHEDULED))
                : taskExecutionRepository.countByExecutionOrganizationIdAndStatusIn(orgId,
                        List.of(TaskStatus.PENDING, TaskStatus.READY, TaskStatus.WAITING_MANUAL, TaskStatus.RETRY_SCHEDULED));

        long totalRetries = orgId == null
                ? retryAttemptRepository.count()
                : retryAttemptRepository.countByTaskExecutionExecutionOrganizationId(orgId);

        long terminal = completed + failed + compensated;
        double successRate = terminal == 0 ? 0.0 : Math.round((completed * 1000.0) / terminal) / 10.0;
        double avgDuration = queryAvgDurationMs(orgId);

        return new DashboardSummaryDto(
                totalWf, activeWf, totalExec, running, waitingManual,
                completed, failed, compensated, pendingTasks, totalRetries,
                successRate, avgDuration
        );
    }

    @Transactional(readOnly = true)
    public DashboardChartsDto getCharts(UserPrincipal actor) {
        Long orgId = SecurityUtils.getScopedOrgId(actor);
        return new DashboardChartsDto(
                queryDailyTrend(orgId, 7),
                queryStatusBreakdown(orgId),
                queryStepPerformance(orgId)
        );
    }

    @Transactional(readOnly = true)
    public List<StepPerformanceDto> getStepPerformance(UserPrincipal actor) {
        return queryStepPerformance(SecurityUtils.getScopedOrgId(actor));
    }

    @Transactional(readOnly = true)
    public List<FailureHotspotDto> getFailureHotspots(UserPrincipal actor) {
        Long orgId = SecurityUtils.getScopedOrgId(actor);
        String sql = "SELECT w.code, w.name, ws.step_code, ws.name AS step_name, " +
                "COALESCE(te.failure_type, 'UNKNOWN') AS failure_type, COUNT(*) AS cnt, " +
                "MAX(te.error_message) AS last_err " +
                "FROM task_executions te " +
                "JOIN workflow_executions we ON we.id = te.execution_id " +
                "JOIN workflows w ON w.id = we.workflow_id " +
                "JOIN workflow_steps ws ON ws.id = te.step_id " +
                "WHERE te.status = 'FAILED' " +
                (orgId != null ? "AND we.organization_id = ? " : "") +
                "GROUP BY w.code, w.name, ws.step_code, ws.name, COALESCE(te.failure_type, 'UNKNOWN') " +
                "ORDER BY cnt DESC";

        Object[] args = orgId != null ? new Object[]{orgId} : new Object[]{};
        return jdbcTemplate.query(sql, (rs, i) -> new FailureHotspotDto(
                rs.getString("code"), rs.getString("name"),
                rs.getString("step_code"), rs.getString("step_name"),
                rs.getString("failure_type"), rs.getLong("cnt"),
                rs.getString("last_err")
        ), args);
    }

    @Transactional(readOnly = true)
    public String exportExecutionsCsv(UserPrincipal actor) {
        Long orgId = SecurityUtils.getScopedOrgId(actor);
        String sql = "SELECT we.execution_key, w.code, w.name, we.status, we.trigger_type, " +
                "we.duration_ms, we.started_at, we.completed_at, we.error_summary " +
                "FROM workflow_executions we " +
                "JOIN workflows w ON w.id = we.workflow_id " +
                (orgId != null ? "WHERE we.organization_id = ? " : "") +
                "ORDER BY we.created_at DESC";
        Object[] args = orgId != null ? new Object[]{orgId} : new Object[]{};

        StringBuilder csv = new StringBuilder();
        csv.append("execution_key,workflow_code,workflow_name,status,trigger_type,duration_ms,started_at,completed_at,error_summary\n");
        jdbcTemplate.query(sql, rs -> {
            csv.append(esc(rs.getString("execution_key"))).append(',')
                    .append(esc(rs.getString("code"))).append(',')
                    .append(esc(rs.getString("name"))).append(',')
                    .append(esc(rs.getString("status"))).append(',')
                    .append(esc(rs.getString("trigger_type"))).append(',')
                    .append(rs.getObject("duration_ms") == null ? "" : rs.getLong("duration_ms")).append(',')
                    .append(esc(String.valueOf(rs.getTimestamp("started_at")))).append(',')
                    .append(esc(String.valueOf(rs.getTimestamp("completed_at")))).append(',')
                    .append(esc(rs.getString("error_summary"))).append('\n');
        }, args);
        return csv.toString();
    }

    private String esc(String v) {
        if (v == null || "null".equals(v)) return "";
        return "\"" + v.replace("\"", "\"\"").replace("\n", " ").replace("\r", " ") + "\"";
    }

    private long countExec(Long orgId, ExecutionStatus status) {
        return orgId == null
                ? executionRepository.countByStatus(status)
                : executionRepository.countByOrganizationIdAndStatus(orgId, status);
    }

    private long queryTotalExecutions(Long orgId) {
        String sql = orgId == null
                ? "SELECT COUNT(*) FROM workflow_executions"
                : "SELECT COUNT(*) FROM workflow_executions WHERE organization_id = ?";
        Long count = orgId == null
                ? jdbcTemplate.queryForObject(sql, Long.class)
                : jdbcTemplate.queryForObject(sql, Long.class, orgId);
        return count == null ? 0L : count;
    }

    private double queryAvgDurationMs(Long orgId) {
        String sql = orgId == null
                ? "SELECT COALESCE(AVG(duration_ms), 0) FROM workflow_executions WHERE duration_ms IS NOT NULL"
                : "SELECT COALESCE(AVG(duration_ms), 0) FROM workflow_executions WHERE duration_ms IS NOT NULL AND organization_id = ?";
        Double avg = orgId == null
                ? jdbcTemplate.queryForObject(sql, Double.class)
                : jdbcTemplate.queryForObject(sql, Double.class, orgId);
        return avg == null ? 0.0 : Math.round(avg * 10.0) / 10.0;
    }

    private List<TimeSeriesPointDto> queryDailyTrend(Long orgId, int days) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Map<String, long[]> buckets = new LinkedHashMap<>();
        for (int i = days - 1; i >= 0; i--) {
            buckets.put(today.minusDays(i).toString(), new long[]{0, 0, 0});
        }
        String sql = "SELECT created_at, status FROM workflow_executions " +
                (orgId != null ? "WHERE organization_id = ?" : "");
        Object[] args = orgId != null ? new Object[]{orgId} : new Object[]{};
        jdbcTemplate.query(sql, rs -> {
            java.sql.Timestamp ts = rs.getTimestamp("created_at");
            if (ts == null) return;
            String day = Instant.ofEpochMilli(ts.getTime()).atZone(ZoneOffset.UTC).toLocalDate().toString();
            long[] arr = buckets.get(day);
            if (arr == null) return;
            arr[2]++;
            String st = rs.getString("status");
            if ("COMPLETED".equals(st)) arr[0]++;
            else if ("FAILED".equals(st) || "COMPENSATED".equals(st)) arr[1]++;
        }, args);

        return buckets.entrySet().stream()
                .map(e -> new TimeSeriesPointDto(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2]))
                .toList();
    }

    private List<StatusBreakdownDto> queryStatusBreakdown(Long orgId) {
        String sql = "SELECT status, COUNT(*) AS cnt FROM workflow_executions " +
                (orgId != null ? "WHERE organization_id = ? " : "") +
                "GROUP BY status ORDER BY cnt DESC";
        Object[] args = orgId != null ? new Object[]{orgId} : new Object[]{};
        return jdbcTemplate.query(sql, (rs, i) -> new StatusBreakdownDto(rs.getString("status"), rs.getLong("cnt")), args);
    }

    private List<StepPerformanceDto> queryStepPerformance(Long orgId) {
        String sql = "SELECT ws.name AS step_name, COALESCE(ws.handler_key, 'manual') AS handler_key, " +
                "COUNT(*) AS total_runs, " +
                "SUM(CASE WHEN te.status = 'FAILED' THEN 1 ELSE 0 END) AS failed_runs, " +
                "COALESCE(AVG(te.duration_ms), 0) AS avg_ms, " +
                "SUM(CASE WHEN te.attempt_count > 1 THEN te.attempt_count - 1 ELSE 0 END) AS retries " +
                "FROM task_executions te " +
                "JOIN workflow_executions we ON we.id = te.execution_id " +
                "JOIN workflow_steps ws ON ws.id = te.step_id " +
                (orgId != null ? "WHERE we.organization_id = ? " : "") +
                "GROUP BY ws.name, COALESCE(ws.handler_key, 'manual') " +
                "ORDER BY total_runs DESC";
        Object[] args = orgId != null ? new Object[]{orgId} : new Object[]{};
        List<StepPerformanceDto> rows = jdbcTemplate.query(sql, (rs, i) -> new StepPerformanceDto(
                rs.getString("step_name"), rs.getString("handler_key"),
                rs.getLong("total_runs"), rs.getLong("failed_runs"),
                Math.round(rs.getDouble("avg_ms") * 10.0) / 10.0,
                rs.getLong("retries")
        ), args);
        return rows.size() > 10 ? rows.subList(0, 10) : rows;
    }
}
