package com.nexflow.repository;

import com.nexflow.domain.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
    @Query("SELECT a FROM AuditLog a WHERE (:orgId IS NULL OR a.organization.id = :orgId) " +
           "AND (:action IS NULL OR a.action = :action) " +
           "AND (:entityType IS NULL OR a.entityType = :entityType) " +
           "AND (:search IS NULL OR LOWER(a.summary) LIKE LOWER(CONCAT('%', :search, '%')) " +
           "OR LOWER(a.actorEmail) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<AuditLog> searchAuditLogs(@Param("orgId") Long orgId,
                                   @Param("action") String action,
                                   @Param("entityType") String entityType,
                                   @Param("search") String search,
                                   Pageable pageable);
}
