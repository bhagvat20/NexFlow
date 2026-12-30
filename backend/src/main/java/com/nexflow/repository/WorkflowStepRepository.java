package com.nexflow.repository;

import com.nexflow.domain.entity.WorkflowStep;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface WorkflowStepRepository extends JpaRepository<WorkflowStep, Long> {
    List<WorkflowStep> findByWorkflowVersionIdOrderByStepOrderAscIdAsc(Long workflowVersionId);
}
