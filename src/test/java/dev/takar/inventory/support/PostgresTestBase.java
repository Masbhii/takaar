package dev.takar.inventory.support;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

public abstract class PostgresTestBase {

    @ServiceConnection
    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16")
            .withDatabaseName("takar_test")
            .withUsername("takar")
            .withPassword("takar")
            .withEnv("POSTGRES_INITDB_ARGS", "--encoding=UTF8 --locale=C");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void registerTestPoolProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "20");
        registry.add("takar.jwt.secret", () -> TestJwtHelper.TEST_SECRET);
        registry.add("takar.jwt.ttl-seconds", () -> "3600");
        registry.add("takar.cors.allowed-origins", () -> "http://localhost:3000");
        registry.add("takar.open-api.public-docs", () -> "true");
    }
}
