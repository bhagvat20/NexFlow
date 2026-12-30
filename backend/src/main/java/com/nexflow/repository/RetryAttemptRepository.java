package com.nexflow.repository;

import com.nexflow.domain.entity.RetryAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface RetryAttemptRepository extends JpaRepository<RetryAttempt, Long> {
    List<RetryAttempt> findByTaskExecutionIdOrderByAttemptNumberAscIdAsc(Long taskExecutionId);
    long countByTaskExecutionExecutionOrganizationId(Long orgId);
}
