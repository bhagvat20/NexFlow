package com.nexflow.domain.enums;

public enum ExecutionStatus {
    PENDING,
    RUNNING,
    WAITING_MANUAL,
    COMPLETED,
    FAILED,
    COMPENSATING,
    COMPENSATED,
    CANCELLED
}
