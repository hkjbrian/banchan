-- 개인정보 보관 기간 파기 배치(예약일 < 기준일 and phone is not null)의 조회용 인덱스
CREATE INDEX idx_reservation_date_phone ON reservation (reservation_date, phone);
