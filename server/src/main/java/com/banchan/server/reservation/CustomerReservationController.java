package com.banchan.server.reservation;

import com.banchan.server.common.ApiResponse;
import com.banchan.server.reservation.dto.CreateReservationRequest;
import com.banchan.server.reservation.dto.CreateReservationResponse;
import com.banchan.server.reservation.dto.ReservationView;
import com.banchan.server.reservation.dto.TodayMenuResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class CustomerReservationController {

    private final CustomerReservationService service;

    @GetMapping("/api/stores/{slug}/today")
    public ApiResponse<TodayMenuResponse> today(@PathVariable String slug) {
        return ApiResponse.success(service.getToday(slug));
    }

    @PostMapping("/api/stores/{slug}/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CreateReservationResponse> create(@PathVariable String slug,
                                                         @Valid @RequestBody CreateReservationRequest request) {
        return ApiResponse.success(service.create(slug, request));
    }

    @GetMapping("/api/reservations/{token}")
    public ApiResponse<ReservationView> get(@PathVariable String token) {
        return ApiResponse.success(service.get(token));
    }

    @PostMapping("/api/reservations/{token}/cancel")
    public ApiResponse<ReservationView> cancel(@PathVariable String token) {
        return ApiResponse.success(service.cancel(token));
    }
}
