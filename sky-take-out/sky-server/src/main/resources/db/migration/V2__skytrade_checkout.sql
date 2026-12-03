-- SkyTrade checkout slice. No backfill or mutation of legacy order tables.
CREATE TABLE skytrade_inventory (
    sku_id BIGINT NOT NULL,
    available INT NOT NULL,
    unit_price DECIMAL(13,2) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (sku_id),
    CONSTRAINT chk_skytrade_inventory_available CHECK (available >= 0),
    CONSTRAINT chk_skytrade_inventory_price CHECK (unit_price >= 0)
) ENGINE=InnoDB;

CREATE TABLE skytrade_checkout_order (
    id BIGINT NOT NULL AUTO_INCREMENT,
    customer_id BIGINT NOT NULL,
    idempotency_key VARCHAR(96) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    total DECIMAL(19,2) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_skytrade_checkout_intent (customer_id, idempotency_key)
) ENGINE=InnoDB;

CREATE TABLE skytrade_checkout_line (
    order_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    unit_price DECIMAL(13,2) NOT NULL,
    PRIMARY KEY (order_id, sku_id),
    CONSTRAINT fk_skytrade_checkout_line_order FOREIGN KEY (order_id) REFERENCES skytrade_checkout_order(id),
    CONSTRAINT chk_skytrade_checkout_quantity CHECK (quantity > 0),
    CONSTRAINT chk_skytrade_checkout_unit_price CHECK (unit_price >= 0)
) ENGINE=InnoDB;
