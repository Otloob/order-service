package com.outloob.order_service.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** V4: customer_id becomes the Long user id that auth-service creates. */
class CustomerIdMigrationTest {

    private JdbcDataSource dataSource;
    private JdbcTemplate jdbc;

    @BeforeEach
    void databaseAtV3() {
        dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(dataSource);
        migrateTo("3");
    }

    @Test
    void acceptsARealUserId() {
        migrateTo("4");

        insertOrderOf(42L);

        assertThat(jdbc.queryForObject("SELECT customer_id FROM orders", Object.class)).isEqualTo(42L);
    }

    @Test
    void stopsWhenOldOrdersExist() {
        insertOrderOf(UUID.randomUUID());

        assertThatThrownBy(() -> migrateTo("4")).isInstanceOf(FlywayException.class);
    }

    private void insertOrderOf(Object customerId) {
        jdbc.update("""
                INSERT INTO orders (id, short_code, customer_id, restaurant_id, status, payment_method,
                                    payment_status, food_subtotal, total, created_at, updated_at)
                VALUES (?, 'TEST0001', ?, ?, 'PLACED', 'CARD', 'PENDING', 15000, 15000, now(), now())
                """, UUID.randomUUID(), customerId, UUID.randomUUID());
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
