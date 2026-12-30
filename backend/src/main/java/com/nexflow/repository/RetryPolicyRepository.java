package com.nexflow.repository;

import com.nexflow.domain.entity.RetryPolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface RetryPolicyRepository extends JpaRepository<RetryPolicy, Long> {
    @Query("SELECT rp FROM RetryPolicy rp WHERE rp.organization IS NULL OR rp.organization.id = :orgId ORDER BY rp.id ASC")
    List<RetryPolicy> findAvailableForOrg(@Param("orgId") Long orgId);
}
