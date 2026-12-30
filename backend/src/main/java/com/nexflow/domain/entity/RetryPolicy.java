package com.nexflow.domain.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "retry_policies", indexes = {
        @Index(name = "idx_rp_org", columnList = "organization_id")
})
public class RetryPolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id")
    private Organization organization;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 400)
    private String description;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts = 3;

    @Column(name = "initial_delay_ms", nullable = false)
    private long initialDelayMs = 1000L;

    @Column(name = "backoff_multiplier", nullable = false)
    private double backoffMultiplier = 2.0;

    @Column(name = "max_delay_ms", nullable = false)
    private long maxDelayMs = 60000L;

    @Column(name = "retryable_errors", length = 500)
    private String retryableErrors;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    public void onCreate() {
        this.createdAt = Instant.now();
    }

    public long calculateDelayMs(int attemptNumber) {
        if (attemptNumber <= 0) {
            return initialDelayMs;
        }
        double computed = initialDelayMs * Math.pow(backoffMultiplier, Math.max(0, attemptNumber - 1));
        return Math.min((long) Math.ceil(computed), maxDelayMs);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Organization getOrganization() { return organization; }
    public void setOrganization(Organization organization) { this.organization = organization; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
    public long getInitialDelayMs() { return initialDelayMs; }
    public void setInitialDelayMs(long initialDelayMs) { this.initialDelayMs = initialDelayMs; }
    public double getBackoffMultiplier() { return backoffMultiplier; }
    public void setBackoffMultiplier(double backoffMultiplier) { this.backoffMultiplier = backoffMultiplier; }
    public long getMaxDelayMs() { return maxDelayMs; }
    public void setMaxDelayMs(long maxDelayMs) { this.maxDelayMs = maxDelayMs; }
    public String getRetryableErrors() { return retryableErrors; }
    public void setRetryableErrors(String retryableErrors) { this.retryableErrors = retryableErrors; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
