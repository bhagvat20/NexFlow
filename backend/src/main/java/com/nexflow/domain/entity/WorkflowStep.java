package com.nexflow.domain.entity;

import com.nexflow.domain.enums.StepType;
import jakarta.persistence.*;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "workflow_steps",
        uniqueConstraints = @UniqueConstraint(name = "uk_ws_wv_code", columnNames = {"workflow_version_id", "step_code"}),
        indexes = @Index(name = "idx_ws_wv_order", columnList = "workflow_version_id, step_order"))
public class WorkflowStep {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workflow_version_id", nullable = false)
    private WorkflowVersion workflowVersion;

    @Column(name = "step_code", nullable = false, length = 80)
    private String stepCode;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(name = "step_order", nullable = false)
    private int stepOrder = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "step_type", nullable = false, length = 30)
    private StepType stepType = StepType.AUTOMATIC;

    @Column(name = "handler_key", length = 80)
    private String handlerKey;

    @Column(name = "compensation_action", length = 80)
    private String compensationAction;

    @Column(name = "timeout_seconds", nullable = false)
    private int timeoutSeconds = 60;

    @Column(name = "assigned_role", length = 50)
    private String assignedRole;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_user_id")
    private User assignedUser;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "retry_policy_id")
    private RetryPolicy retryPolicy;

    @Column(name = "config_json", columnDefinition = "TEXT")
    private String configJson;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "step_dependencies",
            joinColumns = @JoinColumn(name = "step_id"),
            inverseJoinColumns = @JoinColumn(name = "depends_on_step_id")
    )
    private Set<WorkflowStep> dependsOn = new HashSet<>();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public WorkflowVersion getWorkflowVersion() { return workflowVersion; }
    public void setWorkflowVersion(WorkflowVersion workflowVersion) { this.workflowVersion = workflowVersion; }
    public String getStepCode() { return stepCode; }
    public void setStepCode(String stepCode) { this.stepCode = stepCode; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public int getStepOrder() { return stepOrder; }
    public void setStepOrder(int stepOrder) { this.stepOrder = stepOrder; }
    public StepType getStepType() { return stepType; }
    public void setStepType(StepType stepType) { this.stepType = stepType; }
    public String getHandlerKey() { return handlerKey; }
    public void setHandlerKey(String handlerKey) { this.handlerKey = handlerKey; }
    public String getCompensationAction() { return compensationAction; }
    public void setCompensationAction(String compensationAction) { this.compensationAction = compensationAction; }
    public int getTimeoutSeconds() { return timeoutSeconds; }
    public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
    public String getAssignedRole() { return assignedRole; }
    public void setAssignedRole(String assignedRole) { this.assignedRole = assignedRole; }
    public User getAssignedUser() { return assignedUser; }
    public void setAssignedUser(User assignedUser) { this.assignedUser = assignedUser; }
    public RetryPolicy getRetryPolicy() { return retryPolicy; }
    public void setRetryPolicy(RetryPolicy retryPolicy) { this.retryPolicy = retryPolicy; }
    public String getConfigJson() { return configJson; }
    public void setConfigJson(String configJson) { this.configJson = configJson; }
    public Set<WorkflowStep> getDependsOn() { return dependsOn; }
    public void setDependsOn(Set<WorkflowStep> dependsOn) { this.dependsOn = dependsOn; }
}
