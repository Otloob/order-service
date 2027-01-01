-- The rest of the bill, copied from the cart's checkout quote (snapshot, never recalculated here).
-- All money columns are integer piasters. Existing orders had none of these amounts, so they get 0.
ALTER TABLE orders ADD COLUMN service_fee BIGINT NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN small_order_fee BIGINT NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN tax BIGINT NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN promo_discount BIGINT NOT NULL DEFAULT 0;
ALTER TABLE orders ADD COLUMN tip BIGINT NOT NULL DEFAULT 0;

-- Which version of the cart was ordered. consume sends it back after payment.
-- NULL = the order was created before this column existed.
ALTER TABLE orders ADD COLUMN cart_version BIGINT;

ALTER TABLE orders ADD CONSTRAINT ck_orders_quote_amounts_not_negative
    CHECK (service_fee >= 0 AND small_order_fee >= 0 AND tax >= 0 AND promo_discount >= 0 AND tip >= 0);
