package dev.takar.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class IdempotencyTest {

    @Test
    void hashIsStableAndSensitive() {
        String a = Idempotency.requestHash(1, MovementType.OUT, 2, "sale", "INV-1");
        assertThat(a).isEqualTo(Idempotency.requestHash(1, MovementType.OUT, 2, " sale ", "INV-1"));
        assertThat(a).hasSize(64);
        assertThat(a).isNotEqualTo(Idempotency.requestHash(1, MovementType.OUT, 3, "sale", "INV-1"));
        assertThat(a).isNotEqualTo(Idempotency.requestHash(2, MovementType.OUT, 2, "sale", "INV-1"));
        assertThat(a).isNotEqualTo(Idempotency.requestHash(1, MovementType.IN, 2, "sale", "INV-1"));
        assertThat(Idempotency.requestHash(1, MovementType.IN, 1, null, null))
                .isEqualTo(Idempotency.requestHash(1, MovementType.IN, 1, "", ""));
    }

    @Test
    void hashSeparatesFieldsWithNoAmbiguity() {
        assertThat(Idempotency.requestHash(1, MovementType.IN, 1, "a\nb", "c"))
                .isNotEqualTo(Idempotency.requestHash(1, MovementType.IN, 1, "a", "b\nc"));
    }
}
