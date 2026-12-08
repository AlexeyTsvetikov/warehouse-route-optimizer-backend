ALTER TABLE products DROP CONSTRAINT IF EXISTS products_sku_key;
CREATE UNIQUE INDEX ux_products_sku_lower ON products (lower(sku));

ALTER TABLE users DROP CONSTRAINT IF EXISTS users_username_key;
CREATE UNIQUE INDEX ux_users_username_lower ON users (lower(username));

ALTER TABLE orders DROP CONSTRAINT IF EXISTS orders_order_number_key;
CREATE UNIQUE INDEX ux_orders_order_number_lower ON orders (lower(order_number));

ALTER TABLE order_items ADD CONSTRAINT chk_collected_not_exceed_ordered
    CHECK (collected_quantity <= quantity);