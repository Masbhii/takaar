package dev.takar.inventory.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

class DatabaseEncodingCheckTest {

    @Test
    void passesWhenServerEncodingIsUtf8() {
        JdbcClient jdbcClient = mockEncoding("UTF8");
        var check = new DatabaseEncodingCheck(jdbcClient);

        assertThatCode(check::verifyUtf8).doesNotThrowAnyException();
    }

    @Test
    void failsLoudlyWhenServerEncodingIsNotUtf8() {
        JdbcClient jdbcClient = mockEncoding("SQL_ASCII");
        var check = new DatabaseEncodingCheck(jdbcClient);

        assertThatThrownBy(check::verifyUtf8)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("UTF8")
                .hasMessageContaining("SQL_ASCII");
    }

    private JdbcClient mockEncoding(String encoding) {
        JdbcClient jdbcClient = mock(JdbcClient.class);
        JdbcClient.StatementSpec statementSpec = mock(JdbcClient.StatementSpec.class);
        @SuppressWarnings("unchecked")
        JdbcClient.MappedQuerySpec<String> querySpec = mock(JdbcClient.MappedQuerySpec.class);

        when(jdbcClient.sql("SHOW server_encoding")).thenReturn(statementSpec);
        when(statementSpec.query(String.class)).thenReturn(querySpec);
        when(querySpec.single()).thenReturn(encoding);
        return jdbcClient;
    }
}
