package com.banchan.server.reservation;

import lombok.Getter;

@Getter
public enum RejectReason {

    SOLD_OUT("품절"),
    TIME_UNAVAILABLE("그 시간에는 어려워요"),
    OTHER("기타");

    private final String label;

    RejectReason(String label) {
        this.label = label;
    }
}
