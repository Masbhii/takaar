package dev.takar.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MovementTypeTest {

    @Test
    void inOutSigns() {
        assertThat(MovementType.IN.signedDelta(5)).isEqualTo(5);
        assertThat(MovementType.OUT.signedDelta(5)).isEqualTo(-5);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, Integer.MIN_VALUE})
    void inRejectsNonPositive(int quantity) {
        assertThatThrownBy(() -> MovementType.IN.signedDelta(quantity)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, Integer.MIN_VALUE})
    void outRejectsNonPositiveAndMinValueDoesNotWrap(int quantity) {
        assertThatThrownBy(() -> MovementType.OUT.signedDelta(quantity)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void adjustmentSignedAndNonZero() {
        assertThat(MovementType.ADJUSTMENT.signedDelta(-4)).isEqualTo(-4);
        assertThat(MovementType.ADJUSTMENT.signedDelta(4)).isEqualTo(4);
        assertThatThrownBy(() -> MovementType.ADJUSTMENT.signedDelta(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void opnameAdjustmentSignedAndNonZero() {
        assertThat(MovementType.OPNAME_ADJUSTMENT.signedDelta(-3)).isEqualTo(-3);
        assertThat(MovementType.OPNAME_ADJUSTMENT.signedDelta(3)).isEqualTo(3);
        assertThatThrownBy(() -> MovementType.OPNAME_ADJUSTMENT.signedDelta(0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
