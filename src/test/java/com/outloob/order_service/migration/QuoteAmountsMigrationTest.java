package com.outloob.order_service.migration;

import org.flywaydb.core.Flyway;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs the real migration files (the other tests let Hibernate create the tables). */
class QuoteAmountsMigrationTest {

    private final UUID oldOrderId = UUID.randomUUID();
    private JdbcDataSource dataSource;
    private JdbcTemplate jdbc;

    @BeforeEach
    void upgradeADatabaseThatAlreadyHasAnOrder() {
        dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(dataSource);

        migrateTo("2");
        jdbc.update("""
                INSERT INTO orders (id, short_code, customer_id, restaurant_id, status, payment_method,
                                    payment_status, food_subtotal, total, created_at, updated_at)
                VALUES (?, 'OLD00001', ?, ?, 'PLACED', 'CARD', 'PENDING', 15000, 15000, now(), now())
                """, oldOrderId, UUID.randomUUID(), UUID.randomUUID());
        migrateTo("3");
    }

    @Test
    void oldOrdersSurviveWithZeroAmountsAndNoCartVersion() {
        Map<String, Object> order = jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", oldOrderId);

        assertThat(order)
                .containsEntry("total", 15000L)
                .containsEntry("service_fee", 0L)
                .containsEntry("small_order_fee", 0L)
                .containsEntry("tax", 0L)
                .containsEntry("promo_discount", 0L)
                .containsEntry("tip", 0L)
                .containsEntry("cart_version", null);
    }

    @Test
    void refusesANegativeAmount() {
        assertThatThrownBy(() -> jdbc.update("UPDATE orders SET tax = -1 WHERE id = ?", oldOrderId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void migrateTo(String version) {
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .target(version)
                .load()
                .migrate();
    }
}
