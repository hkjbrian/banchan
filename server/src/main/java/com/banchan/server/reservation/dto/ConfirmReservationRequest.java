package com.banchan.server.reservation.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 사장님 확인. 예약 항목마다 확인 수량(0이면 뺌)을 보내고, 함께 품절로 바꿀 오늘 메뉴 항목 ID를 고를 수 있다.
 * 수량이 요청보다 많거나 항목이 빠진 경우는 도메인이 판단한다.
 */
public record ConfirmReservationRequest(
        @NotNull @Size(min = 1, max = 20) List<@NotNull @Valid Line> items,
        List<@NotNull Long> markSoldOutDailyMenuItemIds
) {

    public record Line(
            @NotNull Long reservationItemId,
            @NotNull @Min(0) @Max(20) Integer confirmedQuantity
    ) {
    }

    @JsonIgnore
    @AssertTrue(message = "같은 예약 항목을 두 번 보낼 수 없어요")
    public boolean isItemsDistinct() {
        return items == null
                || items.stream().filter(Objects::nonNull).map(Line::reservationItemId).distinct().count()
                == items.stream().filter(Objects::nonNull).count();
    }

    public Map<Long, Integer> confirmedQuantityByItemId() {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        items.forEach(line -> quantities.put(line.reservationItemId(), line.confirmedQuantity()));
        return quantities;
    }

    public List<Long> soldOutDailyMenuItemIds() {
        return markSoldOutDailyMenuItemIds == null ? List.of() : markSoldOutDailyMenuItemIds;
    }
}
