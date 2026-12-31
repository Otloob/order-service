package com.outloob.order_service.migration;

import org.flywaydb.core.Flyway;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs the real migration files (the other tests let Hibernate create the tables). */
class QuoteAmountsMigrationTest {

    @Test
    void migrationsRunAndRefuseANegativeTax() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:migration_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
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
