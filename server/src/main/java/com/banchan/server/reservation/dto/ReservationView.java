package com.banchan.server.reservation.dto;

import com.banchan.server.common.PhoneNumber;
import com.banchan.server.reservation.Reservation;
import com.banchan.server.reservation.ReservationItem;

import java.time.LocalDateTime;
import java.util.List;

/** 손님이 링크로 보는 예약. 전화번호는 가린 형태로만 나간다. */
public record ReservationView(
        String storeName,
        String storePhone,
        String status,
        LocalDateTime pickupAt,
        List<Item> items,
        long totalPrice,
        String phoneMasked,
        boolean cancellable
) {

    public record Item(String name, int requestedQuantity, Integer confirmedQuantity, long unitPrice) {
    }

    public static ReservationView of(Reservation reservation, LocalDateTime now) {
        boolean cancellable = reservation.getStatus().isActive() && now.isBefore(reservation.getPickupAt());
        return new ReservationView(
                reservation.getStore().getName(),
                reservation.getStore().getPhone(),
                reservation.getStatus().name(),
                reservation.getPickupAt(),
                reservation.getItems().stream().map(ReservationView::toItem).toList(),
                reservation.totalPrice(),
                reservation.getPhone() == null ? null : PhoneNumber.mask(reservation.getPhone()),
                cancellable);
    }

    private static Item toItem(ReservationItem item) {
        return new Item(item.getMenuName(), item.getRequestedQuantity(), item.getConfirmedQuantity(), item.getUnitPrice());
    }
}
