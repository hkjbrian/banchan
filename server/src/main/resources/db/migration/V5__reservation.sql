CREATE TABLE reservation (
    id                   BIGINT      NOT NULL AUTO_INCREMENT,
    store_id             BIGINT      NOT NULL,
    reservation_date     DATE        NOT NULL,
    pickup_at            DATETIME(6) NOT NULL,
    customer_name        VARCHAR(20) NOT NULL,
    phone                VARCHAR(11) NULL,
    status               VARCHAR(20) NOT NULL,
    reject_reason        VARCHAR(20) NULL,
    access_token_hash    VARCHAR(64) NOT NULL,
    requested_at         DATETIME(6) NOT NULL,
    confirmed_at         DATETIME(6) NULL,
    delay_alert_at       DATETIME(6) NOT NULL,
    delay_alert_sent_at  DATETIME(6) NULL,
    expires_at           DATETIME(6) NOT NULL,
    closes_at            DATETIME(6) NOT NULL,
    privacy_consented_at DATETIME(6) NOT NULL,
    created_at           DATETIME(6) NOT NULL,
    updated_at           DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_reservation_access_token_hash UNIQUE (access_token_hash),
    CONSTRAINT fk_reservation_store FOREIGN KEY (store_id) REFERENCES store (id)
);

CREATE INDEX idx_reservation_store_phone_status ON reservation (store_id, phone, status);
CREATE INDEX idx_reservation_store_date ON reservation (store_id, reservation_date);

CREATE TABLE reservation_item (
    id                 BIGINT      NOT NULL AUTO_INCREMENT,
    reservation_id     BIGINT      NOT NULL,
    daily_menu_item_id BIGINT      NOT NULL,
    menu_name          VARCHAR(30) NOT NULL,
    unit_price         BIGINT      NOT NULL,
    requested_quantity INT         NOT NULL,
    confirmed_quantity INT         NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_reservation_item_reservation FOREIGN KEY (reservation_id) REFERENCES reservation (id),
    CONSTRAINT fk_reservation_item_daily_menu_item FOREIGN KEY (daily_menu_item_id) REFERENCES daily_menu_item (id)
);

CREATE TABLE reservation_status_history (
    id             BIGINT        NOT NULL AUTO_INCREMENT,
    reservation_id BIGINT        NOT NULL,
    from_status    VARCHAR(20)   NULL,
    to_status      VARCHAR(20)   NOT NULL,
    actor          VARCHAR(20)   NOT NULL,
    memo           VARCHAR(1000) NULL,
    changed_at     DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_reservation_status_history_reservation FOREIGN KEY (reservation_id) REFERENCES reservation (id)
);
