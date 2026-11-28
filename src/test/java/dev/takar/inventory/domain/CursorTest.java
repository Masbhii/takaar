package dev.takar.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class CursorTest {

    @ParameterizedTest
    @ValueSource(longs = {1L, 42L, 1_000_000_000_000L, Long.MAX_VALUE - 1, Long.MAX_VALUE})
    void cursorRoundTrip(long id) {
        assertThat(Cursor.decode(Cursor.encode(id))).isEqualTo(id);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "###", "abc", "djE6LTU", "djE6YWJj", "djE6MA"})
    void cursorRejectsGarbage(String raw) {
        assertThatThrownBy(() -> Cursor.decode(raw)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cursorRejectsTruncatedToken() {
        String truncated = Cursor.encode(1).substring(2);
        assertThatThrownBy(() -> Cursor.decode(truncated)).isInstanceOf(IllegalArgumentException.class);
    }
}
