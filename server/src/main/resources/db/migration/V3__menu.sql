CREATE TABLE menu_item (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    store_id      BIGINT      NOT NULL,
    name          VARCHAR(30) NOT NULL,
    price         BIGINT      NOT NULL,
    category      VARCHAR(20) NOT NULL,
    display_order INT         NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at    DATETIME(6) NOT NULL,
    updated_at    DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_menu_item_store FOREIGN KEY (store_id) REFERENCES store (id)
);

CREATE TABLE daily_menu (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    store_id   BIGINT      NOT NULL,
    menu_date  DATE        NOT NULL,
    published  BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_daily_menu_store_date UNIQUE (store_id, menu_date),
    CONSTRAINT fk_daily_menu_store FOREIGN KEY (store_id) REFERENCES store (id)
);

CREATE TABLE daily_menu_item (
    id            BIGINT  NOT NULL AUTO_INCREMENT,
    daily_menu_id BIGINT  NOT NULL,
    menu_item_id  BIGINT  NOT NULL,
    price         BIGINT  NOT NULL,
    sold_out      BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (id),
    CONSTRAINT uk_daily_menu_item UNIQUE (daily_menu_id, menu_item_id),
    CONSTRAINT fk_daily_menu_item_menu FOREIGN KEY (daily_menu_id) REFERENCES daily_menu (id),
    CONSTRAINT fk_daily_menu_item_menu_item FOREIGN KEY (menu_item_id) REFERENCES menu_item (id)
);
