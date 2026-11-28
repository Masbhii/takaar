package dev.takar.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class SkuTest {

    @Test
    void skuNormalizes() {
        assertThat(Sku.of("  abc-001 ").value()).isEqualTo("ABC-001");
        assertThat(Sku.of("  abc-001 ").toString()).isEqualTo("ABC-001");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "A", "-AB", "AB CD", "AB/CD", "é1"})
    void skuRejectsBad(String raw) {
        assertThatThrownBy(() -> Sku.of(raw)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void skuRejectsTooLong() {
        assertThatThrownBy(() -> Sku.of("A".repeat(33))).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"AB", "1.2_3-4"})
    void skuAcceptsEdges(String raw) {
        assertThat(Sku.of(raw).value()).isEqualTo(raw);
    }

    @Test
    void skuAcceptsMaxLength() {
        String max = "A".repeat(32);
        assertThat(Sku.of(max).value()).isEqualTo(max);
    }
}
