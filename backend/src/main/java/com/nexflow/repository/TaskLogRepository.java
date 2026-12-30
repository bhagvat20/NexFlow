package com.nexflow.repository;

import com.nexflow.domain.entity.TaskLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface TaskLogRepository extends JpaRepository<TaskLog, Long> {
    List<TaskLog> findByExecutionIdOrderByCreatedAtAscIdAsc(Long executionId);

    @Query("SELECT l FROM TaskLog l WHERE l.execution.id = :executionId " +
           "AND (:level IS NULL OR l.level = :level) " +
           "AND (:search IS NULL OR LOWER(l.message) LIKE LOWER(CONCAT('%', :search, '%'))) " +
           "ORDER BY l.createdAt ASC, l.id ASC")
    Page<TaskLog> searchExecutionLogs(@Param("executionId") Long executionId,
                                      @Param("level") String level,
                                      @Param("search") String search,
                                      Pageable pageable);
}
