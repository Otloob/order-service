package com.outloob.order_service.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the real migration files on a real PostgreSQL in Docker (the other tests let
 * Hibernate create the tables in H2). Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
class QuoteAmountsMigrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Test
    void migrationsRunAndRefuseANegativeTax() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);

        insertOrderWithTax(jdbc, 1400);

        assertThatThrownBy(() -> insertOrderWithTax(jdbc, -1))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_orders_quote_amounts_not_negative");
    }

    private static void insertOrderWithTax(JdbcTemplate jdbc, long tax) {
        jdbc.update("""
                INSERT INTO orders (id, short_code, customer_id, restaurant_id, status, payment_method,
                                    payment_status, food_subtotal, total, tax, created_at, updated_at)
                VALUES (?, 'TEST0001', ?, ?, 'PENDING_PAYMENT', 'CARD', 'PENDING', 15000, 15000, ?, now(), now())
                """, UUID.randomUUID(), 42L, UUID.randomUUID(), tax);
    }
}
