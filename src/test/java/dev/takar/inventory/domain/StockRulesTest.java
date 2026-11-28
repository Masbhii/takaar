package dev.takar.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Random;
import org.junit.jupiter.api.Test;

class StockRulesTest {

    @Test
    void applyBasics() {
        assertThat(StockRules.apply(5, 3)).isEqualTo(8);
        assertThat(StockRules.apply(5, -5)).isEqualTo(0);
    }

    @Test
    void applyInsufficientReportsNumbers() {
        assertThatThrownBy(() -> StockRules.apply(2, -3))
                .isInstanceOf(InsufficientStockException.class)
                .satisfies(ex -> {
                    var ise = (InsufficientStockException) ex;
                    assertThat(ise.available()).isEqualTo(2);
                    assertThat(ise.requested()).isEqualTo(3);
                });
    }

    @Test
    void applyOverflow() {
        assertThatThrownBy(() -> StockRules.apply(Integer.MAX_VALUE, 1)).isInstanceOf(ArithmeticException.class);
    }

    @Test
    void applyRejectsNegativeBalance() {
        assertThatThrownBy(() -> StockRules.apply(-1, 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void lowStockBoundaries() {
        assertThat(StockRules.isLow(3, 3)).as("at level is low").isTrue();
        assertThat(StockRules.isLow(4, 3)).as("above is fine").isFalse();

        assertThat(StockRules.crossedBelow(4, 3, 3)).as("4->3 crosses").isTrue();
        assertThat(StockRules.crossedBelow(3, 2, 3)).as("already low").isFalse();
        assertThat(StockRules.crossedBelow(10, 4, 3)).as("still above").isFalse();
        assertThat(StockRules.crossedBelow(10, 0, 3)).as("jump over crosses").isTrue();
        assertThat(StockRules.crossedBelow(1, 0, 0)).as("level 0 alerts at 0").isTrue();
        assertThat(StockRules.crossedBelow(2, 3, 3)).as("restock never alerts").isFalse();
    }

    @Test
    void randomMovementSequencesNeverGoNegativeAndMatchNaiveSum() {
        Random rng = new Random(42L);
        for (int seq = 0; seq < 1_000; seq++) {
            int balance = rng.nextInt(100);
            long expectedSum = balance;
            int steps = 1 + rng.nextInt(50);

            for (int step = 0; step < steps; step++) {
                int delta = rng.nextInt(201) - 100;
                if (delta == 0) {
                    continue;
                }
                try {
                    int next = StockRules.apply(balance, delta);
                    assertThat(next).isGreaterThanOrEqualTo(0);
                    balance = next;
                    expectedSum += delta;
                    assertThat((long) balance).isEqualTo(expectedSum);
                } catch (InsufficientStockException e) {
                    assertThat((long) balance + delta).isLessThan(0);
                    assertThat(e.available()).isEqualTo(balance);
                    assertThat(e.requested()).isEqualTo(-delta);
                }
            }
            assertThat(balance).isGreaterThanOrEqualTo(0);
            assertThat((long) balance).isEqualTo(expectedSum);
        }
    }
}
