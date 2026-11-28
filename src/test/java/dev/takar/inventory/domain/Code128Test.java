package dev.takar.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class Code128Test {

    @ParameterizedTest
    @ValueSource(strings = {"SKU-001", "a b~"})
    void acceptsPrintableAscii(String value) {
        assertThat(Code128.encodable(value)).isTrue();
    }

    @Test
    void acceptsBoundaryLength48() {
        assertThat(Code128.encodable("A".repeat(48))).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "é", "a\tb"})
    void rejectsInvalidValues(String value) {
        assertThat(Code128.encodable(value)).isFalse();
    }

    @Test
    void rejectsTooLong() {
        assertThat(Code128.encodable("A".repeat(49))).isFalse();
    }
}
