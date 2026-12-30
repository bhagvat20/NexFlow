package com.nexflow.engine;

import com.nexflow.domain.entity.TaskExecution;
import com.nexflow.domain.entity.Workflow;
import com.nexflow.domain.enums.TriggerType;
import com.nexflow.domain.enums.WorkflowStatus;
import com.nexflow.dto.ExecutionDtos.ExecuteWorkflowRequest;
import com.nexflow.repository.TaskExecutionRepository;
import com.nexflow.repository.WorkflowRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

@Service
public class WorkflowSchedulerService {

    private static final Logger log = LoggerFactory.getLogger(WorkflowSchedulerService.class);

    private final TaskExecutionRepository taskExecutionRepository;
    private final WorkflowRepository workflowRepository;
    private final WorkflowExecutionEngine executionEngine;
    private final Executor taskExecutor;

    @Value("${nexflow.scheduler.enabled:true}")
    private boolean schedulerEnabled;

    public WorkflowSchedulerService(TaskExecutionRepository taskExecutionRepository,
                                    WorkflowRepository workflowRepository,
                                    WorkflowExecutionEngine executionEngine,
                                    @Qualifier("workflowTaskExecutor") Executor taskExecutor) {
        this.taskExecutionRepository = taskExecutionRepository;
        this.workflowRepository = workflowRepository;
        this.executionEngine = executionEngine;
        this.taskExecutor = taskExecutor;
    }

    @Scheduled(fixedDelayString = "${nexflow.scheduler.retry-poll-ms:5000}")
    public void processDueRetries() {
        if (!schedulerEnabled) return;
        List<TaskExecution> due = taskExecutionRepository.findDueRetries(Instant.now());
        for (TaskExecution te : due) {
            Long taskId = te.getId();
            log.info("Dispatching scheduled backoff retry for taskExecutionId={}", taskId);
            taskExecutor.execute(() -> executionEngine.runAutomaticTask(taskId, "AUTO_BACKOFF"));
        }
    }

    @Scheduled(fixedDelayString = "${nexflow.scheduler.cron-poll-ms:30000}")
    public void processScheduledWorkflows() {
        if (!schedulerEnabled) return;
        List<Workflow> scheduled = workflowRepository.findByStatusAndScheduleEnabledTrue(WorkflowStatus.ACTIVE);
        ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);

        for (Workflow wf : scheduled) {
            if (wf.getScheduleCron() == null || wf.getScheduleCron().isBlank()) continue;
            try {
                CronExpression expr = CronExpression.parse(wf.getScheduleCron().trim());
                ZonedDateTime base = wf.getLastScheduledAt() != null
                        ? wf.getLastScheduledAt().atZone(ZoneOffset.UTC)
                        : now.minusMinutes(1);
                ZonedDateTime next = expr.next(base);
                if (next != null && !next.isAfter(now)) {
                    wf.setLastScheduledAt(Instant.now());
                    workflowRepository.save(wf);
                    log.info("Triggering scheduled workflow code={} cron={}", wf.getCode(), wf.getScheduleCron());
                    executionEngine.startExecution(null, wf.getId(),
                            new ExecuteWorkflowRequest("SCHED-" + wf.getCode() + "-" + System.currentTimeMillis(),
                                    Map.of("scheduledAt", Instant.now().toString(), "cron", wf.getScheduleCron()),
                                    null, List.of(), false),
                            TriggerType.SCHEDULED);
                }
            } catch (IllegalArgumentException ex) {
                log.warn("Invalid cron expression '{}' for workflow {}: {}", wf.getScheduleCron(), wf.getCode(), ex.getMessage());
            }
        }
    }
}
