-- 시간 규칙 스케줄러(확인 지연 안내·자동 만료·안 옴)의 조회용 인덱스
CREATE INDEX idx_reservation_status_delay_alert_at ON reservation (status, delay_alert_at);
CREATE INDEX idx_reservation_status_expires_at ON reservation (status, expires_at);
CREATE INDEX idx_reservation_status_closes_at ON reservation (status, closes_at);
