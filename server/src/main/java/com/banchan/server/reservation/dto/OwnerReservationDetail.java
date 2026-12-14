package com.banchan.server.reservation.dto;

import com.banchan.server.reservation.Reservation;
import com.banchan.server.reservation.ReservationItem;
import com.banchan.server.reservation.ReservationStatus;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 사장님 예약 상세(확인 화면). 목록 항목에 예약 항목을 더한다. {@code dailyMenuItemId}는
 * 확인할 때 함께 품절로 바꿀 반찬을 고르는 데 쓴다.
 */
public record OwnerReservationDetail(
        Long id,
        ReservationStatus status,
        String customerName,
        String phone,
        LocalDateTime pickupAt,
        LocalDateTime requestedAt,
        int itemCount,
        long totalPrice,
        boolean containsSoldOutItem,
        long noShowCount,
        List<Item> items
) {

    public record Item(Long reservationItemId, Long dailyMenuItemId, String name, long unitPrice,
                       int requestedQuantity, Integer confirmedQuantity, boolean soldOutNow) {

        static Item of(ReservationItem item) {
            return new Item(item.getId(), item.getDailyMenuItem().getId(), item.getMenuName(), item.getUnitPrice(),
                    item.getRequestedQuantity(), item.getConfirmedQuantity(),
                    OwnerReservationSummary.soldOutNow(item.getDailyMenuItem()));
        }
    }

    public static OwnerReservationDetail of(Reservation reservation, long noShowCount) {
        OwnerReservationSummary s = OwnerReservationSummary.of(reservation, noShowCount);
        return new OwnerReservationDetail(s.id(), s.status(), s.customerName(), s.phone(), s.pickupAt(),
                s.requestedAt(), s.itemCount(), s.totalPrice(), s.containsSoldOutItem(), s.noShowCount(),
                reservation.getItems().stream().map(Item::of).toList());
    }
}
