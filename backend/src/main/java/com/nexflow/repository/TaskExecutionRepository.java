package com.nexflow.repository;

import com.nexflow.domain.entity.TaskExecution;
import com.nexflow.domain.enums.TaskStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TaskExecutionRepository extends JpaRepository<TaskExecution, Long> {
    List<TaskExecution> findByExecutionIdOrderByStepStepOrderAscIdAsc(Long executionId);
    Optional<TaskExecution> findByIdempotencyKey(String idempotencyKey);

    @Query("SELECT t FROM TaskExecution t WHERE t.status = com.nexflow.domain.enums.TaskStatus.RETRY_SCHEDULED " +
           "AND t.nextRetryAt <= :now")
    List<TaskExecution> findDueRetries(@Param("now") Instant now);

    @Query("SELECT t FROM TaskExecution t WHERE (:orgId IS NULL OR t.execution.organization.id = :orgId) " +
           "AND t.status IN :statuses ORDER BY t.updatedAt DESC")
    Page<TaskExecution> findByOrgAndStatuses(@Param("orgId") Long orgId,
                                             @Param("statuses") List<TaskStatus> statuses,
                                             Pageable pageable);

    @Query("SELECT t FROM TaskExecution t WHERE (:orgId IS NULL OR t.execution.organization.id = :orgId) " +
           "AND t.status = com.nexflow.domain.enums.TaskStatus.WAITING_MANUAL " +
           "AND (:assignedUserId IS NULL OR t.assignedUser.id = :assignedUserId OR t.assignedUser IS NULL) " +
           "ORDER BY t.createdAt ASC")
    Page<TaskExecution> findPendingManualTasks(@Param("orgId") Long orgId,
                                               @Param("assignedUserId") Long assignedUserId,
                                               Pageable pageable);

    long countByStatusIn(List<TaskStatus> statuses);
    long countByExecutionOrganizationIdAndStatusIn(Long orgId, List<TaskStatus> statuses);
}
