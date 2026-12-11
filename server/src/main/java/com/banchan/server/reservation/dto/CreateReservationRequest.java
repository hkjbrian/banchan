package com.banchan.server.reservation.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Objects;

/**
 * 동의 여부는 일부러 {@code Boolean}으로 받아 서비스가 검사한다(검증 순서에서 가장 먼저,
 * 전용 오류 코드 PRIVACY_CONSENT_REQUIRED로 답하기 위해).
 */
public record CreateReservationRequest(
        @NotBlank String customerName,
        @NotBlank String phone,
        @NotBlank @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "HH:mm 형식이어야 해요") String pickupTime,
        @NotNull @Size(min = 1, max = 20) List<@NotNull @Valid Line> items,
        Boolean privacyConsent
) {

    public record Line(
            @NotNull Long dailyMenuItemId,
            @Min(1) @Max(20) int quantity
    ) {
    }

    /** 공백만 있는 이름(전각 공백 포함)을 막고, 길이는 서비스가 쓰는 strip 이후 값으로 센다. */
    @JsonIgnore
    @AssertTrue(message = "이름은 공백을 뺀 1~20자여야 해요")
    public boolean isCustomerNameValid() {
        if (customerName == null) {
            return true; // 누락은 @NotBlank가 잡는다
        }
        int length = customerName.strip().length();
        return length >= 1 && length <= 20;
    }

    @JsonIgnore
    @AssertTrue(message = "같은 반찬을 두 번 담을 수 없어요")
    public boolean isItemsDistinct() {
        return items == null
                || items.stream().filter(Objects::nonNull).map(Line::dailyMenuItemId).distinct().count()
                == items.stream().filter(Objects::nonNull).count();
    }
}
