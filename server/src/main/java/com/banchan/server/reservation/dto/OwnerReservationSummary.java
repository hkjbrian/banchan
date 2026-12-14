package com.banchan.server.reservation.dto;

import com.banchan.server.menu.DailyMenuItem;
import com.banchan.server.reservation.Reservation;
import com.banchan.server.reservation.ReservationStatus;

import java.time.LocalDateTime;

/** 사장님 예약 목록 한 줄. 사장님은 손님에게 전화해야 하므로 전화번호를 전부 보여 준다. */
public record OwnerReservationSummary(
        Long id,
        ReservationStatus status,
        String customerName,
        String phone,
        LocalDateTime pickupAt,
        LocalDateTime requestedAt,
        int itemCount,
        long totalPrice,
        boolean containsSoldOutItem,
        long noShowCount
) {

    public static OwnerReservationSummary of(Reservation reservation, long noShowCount) {
        return new OwnerReservationSummary(
                reservation.getId(),
                reservation.getStatus(),
                reservation.getCustomerName(),
                reservation.getPhone(),
                reservation.getPickupAt(),
                reservation.getRequestedAt(),
                reservation.getItems().size(),
                reservation.totalPrice(),
                containsSoldOutItem(reservation),
                noShowCount);
    }

    /** 아직 확인 전인 예약에 지금 팔 수 없는 반찬이 들어 있으면 표시한다(자동 거절하지 않음). */
    static boolean containsSoldOutItem(Reservation reservation) {
        return reservation.getStatus() == ReservationStatus.REQUESTED
                && reservation.getItems().stream().anyMatch(item -> soldOutNow(item.getDailyMenuItem()));
    }

    static boolean soldOutNow(DailyMenuItem dailyMenuItem) {
        return !dailyMenuItem.isAvailable();
    }
}
