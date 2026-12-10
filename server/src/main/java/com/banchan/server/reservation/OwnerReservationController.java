package com.banchan.server.reservation;

import com.banchan.server.auth.OwnerPrincipal;
import com.banchan.server.common.ApiResponse;
import com.banchan.server.reservation.dto.ConfirmReservationRequest;
import com.banchan.server.reservation.dto.OwnerReservationDetail;
import com.banchan.server.reservation.dto.OwnerReservationSummary;
import com.banchan.server.reservation.dto.RejectReservationRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/owner/reservations")
@RequiredArgsConstructor
public class OwnerReservationController {

    private final OwnerReservationService service;

    /** {@code date}를 주지 않으면 오늘. */
    @GetMapping
    public ApiResponse<List<OwnerReservationSummary>> list(
            @AuthenticationPrincipal OwnerPrincipal principal,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.success(service.list(principal.storeId(), date));
    }

    @GetMapping("/{id}")
    public ApiResponse<OwnerReservationDetail> get(@AuthenticationPrincipal OwnerPrincipal principal,
                                                   @PathVariable Long id) {
        return ApiResponse.success(service.get(principal.storeId(), id));
    }

    @PostMapping("/{id}/confirm")
    public ApiResponse<OwnerReservationDetail> confirm(@AuthenticationPrincipal OwnerPrincipal principal,
                                                       @PathVariable Long id,
                                                       @Valid @RequestBody ConfirmReservationRequest request) {
        return ApiResponse.success(service.confirm(principal.storeId(), id, request));
    }

    @PostMapping("/{id}/reject")
    public ApiResponse<OwnerReservationDetail> reject(@AuthenticationPrincipal OwnerPrincipal principal,
                                                      @PathVariable Long id,
                                                      @Valid @RequestBody RejectReservationRequest request) {
        return ApiResponse.success(service.reject(principal.storeId(), id, request.reason()));
    }

    @PostMapping("/{id}/pickup")
    public ApiResponse<OwnerReservationDetail> pickup(@AuthenticationPrincipal OwnerPrincipal principal,
                                                      @PathVariable Long id) {
        return ApiResponse.success(service.markPickedUp(principal.storeId(), id));
    }

    @PostMapping("/{id}/no-show")
    public ApiResponse<OwnerReservationDetail> noShow(@AuthenticationPrincipal OwnerPrincipal principal,
                                                      @PathVariable Long id) {
        return ApiResponse.success(service.markNoShow(principal.storeId(), id));
    }
}
