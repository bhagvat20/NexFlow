package com.nexflow.domain.enums;

public enum TaskStatus {
    PENDING,
    READY,
    RUNNING,
    WAITING_MANUAL,
    COMPLETED,
    FAILED,
    RETRY_SCHEDULED,
    SKIPPED,
    COMPENSATED,
    CANCELLED
}
