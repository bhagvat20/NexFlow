package com.nexflow.engine;

import com.nexflow.domain.enums.StepType;
import com.nexflow.dto.WorkflowDtos.StepDefinitionRequest;
import com.nexflow.dto.WorkflowDtos.ValidationResultDto;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DagValidatorTest {

    private final DagValidator validator = new DagValidator();
    private final Set<String> handlers = Set.of("order.validate", "payment.verify", "inventory.reserve", "fraud.score", "invoice.generate");

    private StepDefinitionRequest step(String code, int order, String handler, List<String> deps) {
        return new StepDefinitionRequest(code, code, null, order, StepType.AUTOMATIC,
                handler, "COMP_" + code, 60, null, null, null, null, deps);
    }

    @Test
    void validParallelDagGroupsStagesCorrectly() {
        List<StepDefinitionRequest> steps = List.of(
                step("ORDER", 1, "order.validate", List.of()),
                step("PAY", 2, "payment.verify", List.of("ORDER")),
                step("INV", 3, "inventory.reserve", List.of("PAY")),
                step("FRAUD", 3, "fraud.score", List.of("PAY")),
                step("INVOICE", 4, "invoice.generate", List.of("INV", "FRAUD"))
        );

        ValidationResultDto res = validator.validate(steps, handlers);
        assertThat(res.valid()).isTrue();
        assertThat(res.errors()).isEmpty();
        assertThat(res.executionStages()).hasSize(4);
        assertThat(res.executionStages().get(2)).containsExactlyInAnyOrder("INV", "FRAUD");
        assertThat(res.topologicalOrder()).hasSize(5);
    }

    @Test
    void detectsCircularDependency() {
        List<StepDefinitionRequest> steps = List.of(
                step("A", 1, "order.validate", List.of("C")),
                step("B", 2, "payment.verify", List.of("A")),
                step("C", 3, "inventory.reserve", List.of("B"))
        );

        ValidationResultDto res = validator.validate(steps, handlers);
        assertThat(res.valid()).isFalse();
        assertThat(res.errors()).anyMatch(e -> e.toLowerCase().contains("circular"));
    }

    @Test
    void detectsSelfDependencyAndUnknownDependency() {
        List<StepDefinitionRequest> steps = List.of(
                step("A", 1, "order.validate", List.of("A")),
                step("B", 2, "payment.verify", List.of("MISSING_STEP"))
        );

        ValidationResultDto res = validator.validate(steps, handlers);
        assertThat(res.valid()).isFalse();
        assertThat(res.errors()).anyMatch(e -> e.contains("cannot depend on itself"));
        assertThat(res.errors()).anyMatch(e -> e.contains("unknown dependency 'MISSING_STEP'"));
    }

    @Test
    void detectsDuplicateStepCodes() {
        List<StepDefinitionRequest> steps = List.of(
                step("DUP", 1, "order.validate", List.of()),
                step("DUP", 2, "payment.verify", List.of())
        );

        ValidationResultDto res = validator.validate(steps, handlers);
        assertThat(res.valid()).isFalse();
        assertThat(res.errors()).anyMatch(e -> e.contains("Duplicate stepCode"));
    }

    @Test
    void rejectsEmptyWorkflow() {
        ValidationResultDto res = validator.validate(List.of(), handlers);
        assertThat(res.valid()).isFalse();
        assertThat(res.errors()).isNotEmpty();
    }
}
