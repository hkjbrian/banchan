package com.banchan.server.reservation;

import com.banchan.server.common.BusinessException;
import com.banchan.server.store.Store;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

@Component
@EnableConfigurationProperties(ReservationProperties.class)
public class PickupSlotPolicy {

    private final ReservationProperties properties;

    public PickupSlotPolicy(ReservationProperties properties) {
        this.properties = properties;
    }

    public List<LocalTime> availableSlots(Store store, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        if (!store.isOpenOn(today)) {
            return List.of();
        }
        LocalTime start = roundUpToSlot(now.plusMinutes(properties.leadMinutes()));
        if (start.isBefore(store.getOpenTime())) {
            start = store.getOpenTime();
        }
        LocalTime last = store.getCloseTime().minusMinutes(properties.lastSlotBeforeCloseMinutes());
        List<LocalTime> slots = new ArrayList<>();
        for (LocalTime slot = start; !slot.isAfter(last); slot = slot.plusMinutes(properties.slotMinutes())) {
            slots.add(slot);
            if (slot.plusMinutes(properties.slotMinutes()).isBefore(slot)) {
                break; // 자정 넘김 방지
            }
        }
        return slots;
    }

    public void validate(Store store, LocalDateTime now, LocalTime pickupTime) {
        if (!availableSlots(store, now).contains(pickupTime)) {
            throw new BusinessException(ReservationErrorCode.INVALID_PICKUP_TIME);
        }
    }

    public LocalDateTime expiresAt(LocalDateTime requestedAt, LocalDateTime pickupAt) {
        LocalDateTime byRequest = requestedAt.plusMinutes(properties.expireAfterMinutes());
        LocalDateTime byPickup = pickupAt.minusMinutes(properties.expireBeforePickupMinutes());
        return byRequest.isBefore(byPickup) ? byRequest : byPickup;
    }

    public LocalDateTime delayAlertAt(LocalDateTime requestedAt) {
        return requestedAt.plusMinutes(properties.delayAlertMinutes());
    }

    private LocalTime roundUpToSlot(LocalDateTime time) {
        int slot = properties.slotMinutes();
        int minuteOfDay = time.getHour() * 60 + time.getMinute();
        boolean exact = time.getSecond() == 0 && time.getNano() == 0;
        int rounded = ((minuteOfDay + (exact ? 0 : 1) + slot - 1) / slot) * slot;
        if (rounded >= 24 * 60) {
            return LocalTime.MAX;
        }
        return LocalTime.of(rounded / 60, rounded % 60);
    }
}
