package com.nexflow.domain.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "retry_attempts", indexes = @Index(name = "idx_ra_te", columnList = "task_execution_id"))
public class RetryAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_execution_id", nullable = false)
    private TaskExecution taskExecution;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber;

    @Column(nullable = false, length = 30)
    private String status;

    @Column(name = "trigger_source", nullable = false, length = 30)
    private String triggerSource = "AUTO_BACKOFF";

    @Column(name = "delay_applied_ms", nullable = false)
    private long delayAppliedMs = 0L;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "triggered_by_user_id")
    private User triggeredBy;

    @Column(name = "executed_at", nullable = false)
    private Instant executedAt;

    @PrePersist
    public void onCreate() {
        if (this.executedAt == null) {
            this.executedAt = Instant.now();
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public TaskExecution getTaskExecution() { return taskExecution; }
    public void setTaskExecution(TaskExecution taskExecution) { this.taskExecution = taskExecution; }
    public int getAttemptNumber() { return attemptNumber; }
    public void setAttemptNumber(int attemptNumber) { this.attemptNumber = attemptNumber; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getTriggerSource() { return triggerSource; }
    public void setTriggerSource(String triggerSource) { this.triggerSource = triggerSource; }
    public long getDelayAppliedMs() { return delayAppliedMs; }
    public void setDelayAppliedMs(long delayAppliedMs) { this.delayAppliedMs = delayAppliedMs; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public User getTriggeredBy() { return triggeredBy; }
    public void setTriggeredBy(User triggeredBy) { this.triggeredBy = triggeredBy; }
    public Instant getExecutedAt() { return executedAt; }
    public void setExecutedAt(Instant executedAt) { this.executedAt = executedAt; }
}
