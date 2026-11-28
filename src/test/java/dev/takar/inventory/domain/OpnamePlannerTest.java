package dev.takar.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OpnamePlannerTest {

    @Test
    void opnamePlansOnlyVariances() {
        var plan = OpnamePlanner.plan(
                List.of(
                        new OpnamePlanner.Line(1, 10, 8),
                        new OpnamePlanner.Line(2, 5, 5),
                        new OpnamePlanner.Line(3, 7, 9)),
                Map.of(1L, 9, 2L, 5, 3L, 7));

        assertThat(plan.ok()).isTrue();
        assertThat(plan.adjustments())
                .containsExactly(new OpnamePlanner.Adjustment(1, -2), new OpnamePlanner.Adjustment(3, 2));
    }

    @Test
    void opnameConflictWhenLaterSalesMakeVarianceImpossible() {
        var plan = OpnamePlanner.plan(List.of(new OpnamePlanner.Line(1, 5, 1)), Map.of(1L, 1));

        assertThat(plan.ok()).isFalse();
        assertThat(plan.conflicts()).containsExactly(new OpnamePlanner.Conflict(1, -4, 1));
    }

    @Test
    void opnameMissingItemIsAConflict() {
        var plan = OpnamePlanner.plan(List.of(new OpnamePlanner.Line(9, 1, 2)), Map.of());

        assertThat(plan.ok()).isFalse();
        assertThat(plan.conflicts()).containsExactly(new OpnamePlanner.Conflict(9, 1, null));
    }

    @Test
    void opnameLineRejectsNegatives() {
        assertThatThrownBy(() -> new OpnamePlanner.Line(1, -1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OpnamePlanner.Line(1, 0, -1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void opnameWithOnlyZeroVariancesProducesEmptyOkPlan() {
        var plan = OpnamePlanner.plan(List.of(new OpnamePlanner.Line(1, 4, 4)), Map.of(1L, 4));

        assertThat(plan.ok()).isTrue();
        assertThat(plan.adjustments()).isEmpty();
        assertThat(plan.conflicts()).isEmpty();
    }
}
