package dev.takar.inventory.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class DatabaseEncodingCheck implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseEncodingCheck.class);
    static final String EXPECTED_ENCODING = "UTF8";

    private final JdbcClient jdbcClient;

    public DatabaseEncodingCheck(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void run(ApplicationArguments args) {
        verifyUtf8();
    }

    public void verifyUtf8() {
        String encoding =
                jdbcClient.sql("SHOW server_encoding").query(String.class).single();
        if (!EXPECTED_ENCODING.equalsIgnoreCase(encoding)) {
            throw new IllegalStateException(
                    "Database server_encoding must be UTF8, but found '%s'. Recreate the database with ENCODING 'UTF8'."
                            .formatted(encoding));
        }
        log.info("Verified PostgreSQL server_encoding={}", encoding);
    }
}
