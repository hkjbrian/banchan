package com.banchan.server.reservation.dto;

import com.banchan.server.reservation.RejectReason;
import jakarta.validation.constraints.NotNull;

public record RejectReservationRequest(@NotNull RejectReason reason) {
}
