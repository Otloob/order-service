package com.outloob.order_service.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V5: customer_id becomes the Long user id that auth-service creates.
 * Runs on a real PostgreSQL in Docker, and is skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
class CustomerIdMigrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    private DriverManagerDataSource dataSource;
    private JdbcTemplate jdbc;

    @BeforeEach
    void databaseAtV4() {
        dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        flyway(null).clean();   // every test starts from an empty database
        migrateTo("4");
    }

    @Test
    void acceptsARealUserId() {
        migrateTo("5");

        insertOrderOf(42L);

        assertThat(jdbc.queryForObject("SELECT customer_id FROM orders", Object.class)).isEqualTo(42L);
    }

    @Test
    void stopsWhenOldOrdersExist() {
        insertOrderOf(UUID.randomUUID());

        assertThatThrownBy(() -> migrateTo("5")).isInstanceOf(FlywayException.class);
    }

    private void insertOrderOf(Object customerId) {
        jdbc.update("""
                INSERT INTO orders (id, short_code, customer_id, restaurant_id, status, payment_method,
                                    payment_status, food_subtotal, total, created_at, updated_at)
                VALUES (?, 'TEST0001', ?, ?, 'PLACED', 'CARD', 'PENDING', 15000, 15000, now(), now())
                """, UUID.randomUUID(), customerId, UUID.randomUUID());
    }

    private void migrateTo(String version) {
        flyway(version).migrate();
    }

    private Flyway flyway(String target) {
        var config = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .cleanDisabled(false);
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }
}
