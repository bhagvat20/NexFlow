package com.nexflow.repository;

import com.nexflow.domain.entity.WorkflowExecution;
import com.nexflow.domain.enums.ExecutionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface WorkflowExecutionRepository extends JpaRepository<WorkflowExecution, Long> {
    Optional<WorkflowExecution> findByExecutionKey(String executionKey);
    Optional<WorkflowExecution> findByOrganizationIdAndIdempotencyKey(Long orgId, String idempotencyKey);

    @Query("SELECT e FROM WorkflowExecution e WHERE (:orgId IS NULL OR e.organization.id = :orgId) " +
           "AND (:workflowId IS NULL OR e.workflow.id = :workflowId) " +
           "AND (:status IS NULL OR e.status = :status) " +
           "AND (:search IS NULL OR LOWER(e.executionKey) LIKE LOWER(CONCAT('%', :search, '%')) " +
           "OR LOWER(e.workflow.name) LIKE LOWER(CONCAT('%', :search, '%')) " +
           "OR LOWER(e.workflow.code) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<WorkflowExecution> searchExecutions(@Param("orgId") Long orgId,
                                             @Param("workflowId") Long workflowId,
                                             @Param("status") ExecutionStatus status,
                                             @Param("search") String search,
                                             Pageable pageable);

    List<WorkflowExecution> findTop10ByOrganizationIdOrderByCreatedAtDesc(Long orgId);
    List<WorkflowExecution> findTop10ByOrderByCreatedAtDesc();

    long countByStatus(ExecutionStatus status);
    long countByOrganizationIdAndStatus(Long orgId, ExecutionStatus status);
}
