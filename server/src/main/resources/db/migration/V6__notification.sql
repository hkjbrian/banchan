CREATE TABLE notification_outbox (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    type            VARCHAR(40)  NOT NULL,
    channel         VARCHAR(20)  NOT NULL,
    store_id        BIGINT       NOT NULL,
    reservation_id  BIGINT       NOT NULL,
    recipient       VARCHAR(20)  NOT NULL,
    title           VARCHAR(100) NULL,
    body            VARCHAR(1000) NOT NULL,
    status          VARCHAR(20)  NOT NULL,
    attempts        INT          NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6)  NOT NULL,
    dedup_key       VARCHAR(80)  NOT NULL,
    created_at      DATETIME(6)  NOT NULL,
    updated_at      DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_notification_outbox_dedup_key UNIQUE (dedup_key)
);

CREATE INDEX idx_notification_outbox_status_next_attempt ON notification_outbox (status, next_attempt_at);
