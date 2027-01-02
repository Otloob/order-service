-- The app sends the same key when it repeats a request (double tap, lost answer), so one key = one order.
-- Orders created before this column have NULL; PostgreSQL does not treat NULLs as duplicates.
ALTER TABLE orders ADD COLUMN idempotency_key UUID;

ALTER TABLE orders ADD CONSTRAINT uk_orders_customer_idempotency_key UNIQUE (customer_id, idempotency_key);
