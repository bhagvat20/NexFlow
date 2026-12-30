package com.nexflow.repository;

import com.nexflow.domain.entity.Workflow;
import com.nexflow.domain.enums.WorkflowStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface WorkflowRepository extends JpaRepository<Workflow, Long> {
    Optional<Workflow> findByOrganizationIdAndCode(Long orgId, String code);
    boolean existsByOrganizationIdAndCode(Long orgId, String code);

    @Query("SELECT w FROM Workflow w WHERE (:orgId IS NULL OR w.organization.id = :orgId) " +
           "AND (:status IS NULL OR w.status = :status) " +
           "AND (:category IS NULL OR LOWER(w.category) = LOWER(:category)) " +
           "AND (:search IS NULL OR LOWER(w.name) LIKE LOWER(CONCAT('%', :search, '%')) " +
           "OR LOWER(w.code) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<Workflow> searchWorkflows(@Param("orgId") Long orgId,
                                   @Param("status") WorkflowStatus status,
                                   @Param("category") String category,
                                   @Param("search") String search,
                                   Pageable pageable);

    List<Workflow> findByStatusAndScheduleEnabledTrue(WorkflowStatus status);

    long countByOrganizationId(Long orgId);
    long countByOrganizationIdAndStatus(Long orgId, WorkflowStatus status);
    long countByStatus(WorkflowStatus status);
}
