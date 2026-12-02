package dev.takar.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.takar.inventory.support.PostgresTestBase;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ApplicationContextIT extends PostgresTestBase {

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void contextLoadsAndFlywayCreatesAllTables() {
        String encoding =
                jdbcClient.sql("SHOW server_encoding").query(String.class).single();
        assertThat(encoding).isEqualTo("UTF8");

        List<String> tables = jdbcClient.sql("""
                        SELECT table_name
                        FROM information_schema.tables
                        WHERE table_schema = 'public'
                        ORDER BY table_name
                        """).query(String.class).list();

        assertThat(tables)
                .contains(
                        "flyway_schema_history",
                        "item_audit",
                        "items",
                        "low_stock_events",
                        "opname_lines",
                        "opname_sessions",
                        "sku_prefixes",
                        "stock_movements",
                        "units",
                        "users");
    }

    @Test
    void actuatorHealthIsUpWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
