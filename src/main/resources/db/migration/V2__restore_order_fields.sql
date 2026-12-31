-- Fields needed by checkout (cart, fees, address), payment and delivery.
-- All money columns are integer piasters.
ALTER TABLE orders ADD COLUMN cart_id UUID;
ALTER TABLE orders ADD COLUMN driver_id UUID;
ALTER TABLE orders ADD COLUMN payment_id VARCHAR(64);
ALTER TABLE orders ADD COLUMN delivery_fee BIGINT NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN delivery_address VARCHAR(1000);
ALTER TABLE orders ADD COLUMN notes VARCHAR(1000);

ALTER TABLE order_items ADD COLUMN options VARCHAR(1000);

-- Restaurant inbox: orders of one restaurant filtered by status.
CREATE INDEX idx_orders_restaurant_id_status ON orders (restaurant_id, status);
