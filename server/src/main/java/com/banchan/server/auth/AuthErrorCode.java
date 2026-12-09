package com.banchan.server.auth;

import com.banchan.server.common.ErrorCode;
import org.springframework.http.HttpStatus;

public enum AuthErrorCode implements ErrorCode {

    OWNER_NOT_INVITED(HttpStatus.FORBIDDEN, "초대를 받은 사장님만 로그인할 수 있어요"),
    INVITE_NOT_FOUND(HttpStatus.NOT_FOUND, "초대 링크를 찾을 수 없어요"),
    INVITE_EXPIRED(HttpStatus.GONE, "초대 링크가 만료됐어요"),
    INVITE_ALREADY_USED(HttpStatus.CONFLICT, "이미 사용된 초대 링크예요"),
    ALREADY_JOINED_OTHER_STORE(HttpStatus.CONFLICT, "이미 다른 가게에 연결된 계정이에요"),
    KAKAO_AUTH_FAILED(HttpStatus.UNAUTHORIZED, "카카오 로그인 정보가 올바르지 않아요"),
    KAKAO_API_ERROR(HttpStatus.BAD_GATEWAY, "카카오와 통신하지 못했어요");

    private final HttpStatus status;
    private final String message;

    AuthErrorCode(HttpStatus status, String message) {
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
