package dev.takar.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class SkuPrefixCodeTest {

    @Test
    void normalizesAndFormatsSequentialSkus() {
        SkuPrefixCode prefix = SkuPrefixCode.of("  mkr ");
        assertThat(prefix.value()).isEqualTo("MKR");
        assertThat(prefix.formatSku(1).value()).isEqualTo("MKR-001");
        assertThat(prefix.formatSku(42).value()).isEqualTo("MKR-042");
        assertThat(prefix.formatSku(999).value()).isEqualTo("MKR-999");
        assertThat(prefix.formatSku(1000).value()).isEqualTo("MKR-1000");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "A", "M1", "MKR-1", "AB CD", "ABCDEFGHIJK", "ÉÉ"})
    void rejectsInvalidPrefixCodes(String raw) {
        assertThatThrownBy(() -> SkuPrefixCode.of(raw)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNonPositiveSequenceNumber() {
        SkuPrefixCode prefix = SkuPrefixCode.of("MKR");
        assertThatThrownBy(() -> prefix.formatSku(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> prefix.formatSku(-5)).isInstanceOf(IllegalArgumentException.class);
    }
}
