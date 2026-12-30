package com.nexflow.domain.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "task_logs", indexes = {
        @Index(name = "idx_tl_exec", columnList = "execution_id"),
        @Index(name = "idx_tl_te", columnList = "task_execution_id"),
        @Index(name = "idx_tl_level", columnList = "level")
})
public class TaskLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "execution_id", nullable = false)
    private WorkflowExecution execution;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "task_execution_id")
    private TaskExecution taskExecution;

    @Column(nullable = false, length = 20)
    private String level = "INFO";

    @Column(nullable = false, length = 40)
    private String category = "ENGINE";

    @Column(nullable = false, length = 1200)
    private String message;

    @Column(name = "metadata_json", columnDefinition = "TEXT")
    private String metadataJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    public void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public WorkflowExecution getExecution() { return execution; }
    public void setExecution(WorkflowExecution execution) { this.execution = execution; }
    public TaskExecution getTaskExecution() { return taskExecution; }
    public void setTaskExecution(TaskExecution taskExecution) { this.taskExecution = taskExecution; }
    public String getLevel() { return level; }
    public void setLevel(String level) { this.level = level; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getMetadataJson() { return metadataJson; }
    public void setMetadataJson(String metadataJson) { this.metadataJson = metadataJson; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
