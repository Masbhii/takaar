package dev.takar.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CsvFormatterTest {

    @Test
    void formatsPlainAndRfc4180SpecialCharacters() {
        assertThat(CsvFormatter.text(null)).isEmpty();
        assertThat(CsvFormatter.text("")).isEmpty();
        assertThat(CsvFormatter.text("Bolt M8")).isEqualTo("Bolt M8");
        assertThat(CsvFormatter.text("Bolt, M8")).isEqualTo("\"Bolt, M8\"");
        assertThat(CsvFormatter.text("Bolt \"A2\"")).isEqualTo("\"Bolt \"\"A2\"\"\"");
        assertThat(CsvFormatter.text("Line1\nLine2")).isEqualTo("\"Line1\nLine2\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"=SUM(A1:A5)", "+1+2", "-2+3", "@SUM(1,2)", "\t=1+1", "\r=1+1"})
    void neutralizesCsvFormulaInjectionOnUntrustedText(String payload) {
        String formatted = CsvFormatter.text(payload);
        assertThat(formatted.startsWith("'") || formatted.startsWith("\"'")).isTrue();
    }

    @Test
    void rawPreservesNegativeNumbersAndJoinsRowWithCrLf() {
        assertThat(CsvFormatter.raw(-5)).isEqualTo("-5");
        assertThat(CsvFormatter.row("1", "SKU-1", CsvFormatter.raw(-5))).isEqualTo("1,SKU-1,-5\r\n");
    }
}
