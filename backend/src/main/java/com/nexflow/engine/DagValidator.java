package com.nexflow.engine;

import com.nexflow.domain.enums.StepType;
import com.nexflow.dto.WorkflowDtos.StepDefinitionRequest;
import com.nexflow.dto.WorkflowDtos.ValidationResultDto;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class DagValidator {

    public ValidationResultDto validate(List<StepDefinitionRequest> steps, Set<String> registeredHandlers) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (steps == null || steps.isEmpty()) {
            errors.add("Workflow must contain at least one step.");
            return new ValidationResultDto(false, errors, warnings, List.of(), List.of());
        }

        Map<String, StepDefinitionRequest> byCode = new LinkedHashMap<>();
        for (StepDefinitionRequest step : steps) {
            if (step.stepCode() == null || step.stepCode().isBlank()) {
                errors.add("Every step must have a valid stepCode.");
                continue;
            }
            if (byCode.putIfAbsent(step.stepCode(), step) != null) {
                errors.add("Duplicate stepCode detected: " + step.stepCode());
            }
            if (step.stepType() == StepType.AUTOMATIC) {
                if (step.handlerKey() == null || step.handlerKey().isBlank()) {
                    errors.add("Automatic step '" + step.stepCode() + "' requires a handlerKey.");
                } else if (registeredHandlers != null && !registeredHandlers.isEmpty()
                        && !registeredHandlers.contains(step.handlerKey())) {
                    warnings.add("Step '" + step.stepCode() + "' uses custom handlerKey '" + step.handlerKey()
                            + "' which will fall back to the generic HTTP/task simulator.");
                }
            }
            if (step.stepType() == StepType.MANUAL && (step.assignedRole() == null || step.assignedRole().isBlank())
                    && step.assignedUserId() == null) {
                warnings.add("Manual step '" + step.stepCode() + "' has no assigned role or user; it will be open to all Operators.");
            }
            if (step.compensationAction() == null || step.compensationAction().isBlank()) {
                warnings.add("Step '" + step.stepCode() + "' has no compensationAction configured for partial-failure rollback.");
            }
        }

        // Build adjacency list & in-degree for Kahn's topological sort + stage grouping
        Map<String, Set<String>> dependents = new LinkedHashMap<>();
        Map<String, Integer> inDegree = new LinkedHashMap<>();
        for (String code : byCode.keySet()) {
            dependents.put(code, new LinkedHashSet<>());
            inDegree.put(code, 0);
        }

        for (StepDefinitionRequest step : byCode.values()) {
            List<String> deps = step.dependsOnStepCodes() == null ? List.of() : step.dependsOnStepCodes();
            Set<String> seenDeps = new HashSet<>();
            for (String dep : deps) {
                if (dep.equals(step.stepCode())) {
                    errors.add("Step '" + step.stepCode() + "' cannot depend on itself.");
                    continue;
                }
                if (!byCode.containsKey(dep)) {
                    errors.add("Step '" + step.stepCode() + "' references unknown dependency '" + dep + "'.");
                    continue;
                }
                if (seenDeps.add(dep)) {
                    dependents.get(dep).add(step.stepCode());
                    inDegree.put(step.stepCode(), inDegree.get(step.stepCode()) + 1);
                }
            }
        }

        // Kahn's algorithm grouped into parallel execution stages
        List<String> topoOrder = new ArrayList<>();
        List<List<String>> stages = new ArrayList<>();
        List<String> currentStage = inDegree.entrySet().stream()
                .filter(e -> e.getValue() == 0)
                .map(Map.Entry::getKey)
                .toList();

        while (!currentStage.isEmpty()) {
            stages.add(currentStage);
            topoOrder.addAll(currentStage);
            List<String> nextStage = new ArrayList<>();
            for (String node : currentStage) {
                for (String next : dependents.get(node)) {
                    int remaining = inDegree.get(next) - 1;
                    inDegree.put(next, remaining);
                    if (remaining == 0) {
                        nextStage.add(next);
                    }
                }
            }
            currentStage = nextStage;
        }

        if (topoOrder.size() != byCode.size()) {
            errors.add("Circular dependency detected in workflow steps. Workflows must form a valid DAG.");
        }

        return new ValidationResultDto(errors.isEmpty(), errors, warnings, topoOrder, stages);
    }
}
