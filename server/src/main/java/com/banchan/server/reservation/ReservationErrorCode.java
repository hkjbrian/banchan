package com.banchan.server.reservation;

import com.banchan.server.common.ErrorCode;
import org.springframework.http.HttpStatus;

public enum ReservationErrorCode implements ErrorCode {

    INVALID_PICKUP_TIME(HttpStatus.BAD_REQUEST, "선택할 수 없는 픽업 시간이에요"),
    STORE_CLOSED_TODAY(HttpStatus.CONFLICT, "오늘은 영업하지 않아요"),
    DAILY_MENU_NOT_PUBLISHED(HttpStatus.CONFLICT, "오늘의 메뉴가 아직 공개되지 않았어요"),
    ITEM_NOT_AVAILABLE(HttpStatus.BAD_REQUEST, "오늘 메뉴에 없는 반찬이에요"),
    TOO_MANY_ACTIVE_RESERVATIONS(HttpStatus.CONFLICT, "진행 중인 예약이 너무 많아요"),
    PRIVACY_CONSENT_REQUIRED(HttpStatus.BAD_REQUEST, "개인정보 수집·이용에 동의해 주세요"),
    RESERVATION_NOT_FOUND(HttpStatus.NOT_FOUND, "예약을 찾을 수 없어요"),
    INVALID_STATUS_TRANSITION(HttpStatus.CONFLICT, "현재 상태에서는 처리할 수 없어요"),
    ALL_ITEMS_REMOVED(HttpStatus.BAD_REQUEST, "모든 반찬을 뺄 수는 없어요"),
    INVALID_CONFIRMED_QUANTITY(HttpStatus.BAD_REQUEST, "확정 수량이 올바르지 않아요"),
    CANCEL_TOO_LATE(HttpStatus.CONFLICT, "픽업 시간이 임박해 취소할 수 없어요");

    private final HttpStatus status;
    private final String message;

    ReservationErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public String message() {
        return message;
    }
}
