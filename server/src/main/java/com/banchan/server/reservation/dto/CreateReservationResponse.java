package com.banchan.server.reservation.dto;

import com.banchan.server.reservation.Reservation;

import java.time.LocalDateTime;

public record CreateReservationResponse(String reservationToken, String status, LocalDateTime pickupAt) {

    public static CreateReservationResponse of(Reservation reservation, String accessToken) {
        return new CreateReservationResponse(accessToken, reservation.getStatus().name(), reservation.getPickupAt());
    }
}
