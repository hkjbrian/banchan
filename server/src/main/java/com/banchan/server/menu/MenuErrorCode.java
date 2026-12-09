package com.banchan.server.menu;

import com.banchan.server.common.ErrorCode;
import org.springframework.http.HttpStatus;

public enum MenuErrorCode implements ErrorCode {

    MENU_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "반찬을 찾을 수 없어요"),
    DAILY_MENU_NOT_FOUND(HttpStatus.NOT_FOUND, "해당 날짜의 메뉴를 찾을 수 없어요"),
    DAILY_MENU_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 해당 날짜의 메뉴가 있어요"),
    NO_PREVIOUS_DAILY_MENU(HttpStatus.NOT_FOUND, "복사할 이전 메뉴가 없어요"),
    DAILY_MENU_ITEM_IN_USE(HttpStatus.CONFLICT, "예약이 들어온 반찬은 메뉴에서 뺄 수 없어요");

    private final HttpStatus status;
    private final String message;

    MenuErrorCode(HttpStatus status, String message) {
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
