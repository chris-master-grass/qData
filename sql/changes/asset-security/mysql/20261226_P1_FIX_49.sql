CREATE TABLE IF NOT EXISTS da_asset_publication (
    asset_id BIGINT PRIMARY KEY,
    category_id BIGINT NOT NULL,
    display_name VARCHAR(128) NOT NULL,
    update_frequency VARCHAR(24) NOT NULL,
    delivery_status VARCHAR(24) NOT NULL,
    delivery_form VARCHAR(24) NOT NULL,
    description VARCHAR(1024) NOT NULL,
    revision BIGINT NOT NULL,
    changed_by BIGINT NOT NULL,
    changed_at DATETIME(6) NOT NULL,
    KEY ix_market_category (category_id,display_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
