-- الطلب نفسه
CREATE TABLE orders (
    id               BIGSERIAL PRIMARY KEY,
    user_id          BIGINT       NOT NULL,
    restaurant_id    BIGINT       NOT NULL,
    driver_id        BIGINT,                      -- فاضي لحد ما سواق يتعيّن
    status           VARCHAR(30)  NOT NULL,
    subtotal         BIGINT       NOT NULL,       -- الفلوس بالقروش
    delivery_fee     BIGINT       NOT NULL,
    discount         BIGINT       NOT NULL DEFAULT 0,
    total            BIGINT       NOT NULL,
    payment_id       VARCHAR(100),                -- بييجي من payment بعد الحفظ
    cart_id          BIGINT       NOT NULL,
    delivery_address TEXT         NOT NULL,       -- نسخة نصية وقت الطلب
    notes            TEXT,
    version          BIGINT       NOT NULL DEFAULT 0,  -- للـ optimistic locking
    created_at       TIMESTAMP    NOT NULL,
    updated_at       TIMESTAMP    NOT NULL
);

-- الأصناف زي ما كانت وقت الطلب (snapshot)
CREATE TABLE order_items (
    id            BIGSERIAL PRIMARY KEY,
    order_id      BIGINT       NOT NULL REFERENCES orders(id),
    menu_item_id  BIGINT       NOT NULL,
    name          VARCHAR(200) NOT NULL,
    unit_price    BIGINT       NOT NULL,
    quantity      INT          NOT NULL,
    options       TEXT                            -- مثلًا "Double, No onion"
);

-- الـ timeline
CREATE TABLE order_status_history (
    id           BIGSERIAL PRIMARY KEY,
    order_id     BIGINT      NOT NULL REFERENCES orders(id),
    from_status  VARCHAR(30),                     -- فاضي في أول سطر
    to_status    VARCHAR(30) NOT NULL,
    changed_by   VARCHAR(50) NOT NULL,            -- CUSTOMER / RESTAURANT / PAYMENT / DELIVERY / SYSTEM
    changed_at   TIMESTAMP   NOT NULL
);

-- هندوّر بيهم كتير
CREATE INDEX idx_orders_user       ON orders(user_id);
CREATE INDEX idx_orders_restaurant ON orders(restaurant_id, status);
CREATE INDEX idx_items_order       ON order_items(order_id);
CREATE INDEX idx_history_order     ON order_status_history(order_id);