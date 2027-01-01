-- User ids are created by auth-service as BIGINT (Long), not UUID.
-- A UUID cannot be turned into a user id, so there is no conversion: if orders already exist, adding the
-- NOT NULL column fails and PostgreSQL rolls the whole file back. Nothing is deleted or invented.
ALTER TABLE orders DROP COLUMN customer_id;
ALTER TABLE orders ADD COLUMN customer_id BIGINT NOT NULL;

-- The old index was dropped together with the old column.
CREATE INDEX idx_orders_customer_id ON orders (customer_id);
