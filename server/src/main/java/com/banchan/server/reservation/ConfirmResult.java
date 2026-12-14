package com.banchan.server.reservation;

import java.util.List;

/**
 * 사장님 확인 결과. {@code partial}은 하나라도 줄었는지(0개로 뺀 경우 포함),
 * {@code changes}는 줄어든 항목만 예약 항목 순서대로 담는다.
 */
public record ConfirmResult(boolean partial, List<ItemChange> changes) {

    public ConfirmResult {
        changes = List.copyOf(changes);
    }

    public record ItemChange(String menuName, int requested, int confirmed) {
    }
}
