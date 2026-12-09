CREATE TABLE owner (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    kakao_id   BIGINT       NOT NULL,
    nickname   VARCHAR(100) NOT NULL,
    store_id   BIGINT       NULL,
    created_at DATETIME(6)  NOT NULL,
    updated_at DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_owner_kakao_id UNIQUE (kakao_id),
    CONSTRAINT fk_owner_store FOREIGN KEY (store_id) REFERENCES store (id)
);

CREATE TABLE owner_invite (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    store_id   BIGINT      NOT NULL,
    code_hash  VARCHAR(64) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    used_at    DATETIME(6) NULL,
    used_by    BIGINT      NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_owner_invite_code_hash UNIQUE (code_hash),
    CONSTRAINT fk_owner_invite_store FOREIGN KEY (store_id) REFERENCES store (id),
    CONSTRAINT fk_owner_invite_used_by FOREIGN KEY (used_by) REFERENCES owner (id)
);

CREATE TABLE refresh_token (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    owner_id   BIGINT      NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_refresh_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_token_owner FOREIGN KEY (owner_id) REFERENCES owner (id)
);
