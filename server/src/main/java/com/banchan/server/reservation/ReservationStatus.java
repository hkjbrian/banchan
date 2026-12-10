package com.banchan.server.reservation;

import lombok.Getter;

@Getter
public enum ReservationStatus {

    REQUESTED("접수됨"),
    CONFIRMED("확인됨"),
    PICKED_UP("수령함"),
    REJECTED("거절됨"),
    CANCELLED("취소됨"),
    EXPIRED("만료됨"),
    NO_SHOW("안 옴");

    private final String label;

    ReservationStatus(String label) {
        this.label = label;
    }

    /** 가게가 아직 처리 중인 예약(동시 진행 건수 제한의 대상). */
    public boolean isActive() {
        return this == REQUESTED || this == CONFIRMED;
    }
}
