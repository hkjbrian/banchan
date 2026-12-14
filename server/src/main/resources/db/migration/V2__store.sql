CREATE TABLE store (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    name          VARCHAR(100) NOT NULL,
    slug          VARCHAR(40)  NOT NULL,
    phone         VARCHAR(20)  NOT NULL,
    open_time     TIME         NOT NULL,
    close_time    TIME         NOT NULL,
    business_days VARCHAR(40)  NOT NULL,
    created_at    DATETIME(6)  NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_store_slug UNIQUE (slug)
);

CREATE TABLE store_holiday (
    id           BIGINT NOT NULL AUTO_INCREMENT,
    store_id     BIGINT NOT NULL,
    holiday_date DATE   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_store_holiday UNIQUE (store_id, holiday_date),
    CONSTRAINT fk_store_holiday_store FOREIGN KEY (store_id) REFERENCES store (id)
);
