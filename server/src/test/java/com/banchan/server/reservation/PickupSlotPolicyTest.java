package com.banchan.server.reservation;

import com.banchan.server.common.BusinessException;
import com.banchan.server.store.Store;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PickupSlotPolicyTest {

    private final PickupSlotPolicy policy = new PickupSlotPolicy(
            new ReservationProperties(30, 30, 30, 10, 30, 15, 2, 90));
    private final Store store = weekdayStore();

    private static Store weekdayStore() {
        Store store = Store.create("반찬가게", "banchan-shop", "02-123-4567",
                LocalTime.of(9, 0), LocalTime.of(19, 30),
                Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY));
        store.addHoliday(LocalDate.of(2026, 12, 25));
        return store;
    }

    private static LocalDateTime thu(int h, int m) {
        return LocalDateTime.of(2026, 12, 10, h, m);
    }

    @Test
    void slotsStartThirtyMinutesLaterRoundedUp() {
        var slots = policy.availableSlots(store, thu(10, 5));
        assertThat(slots.getFirst()).isEqualTo(LocalTime.of(11, 0));
        assertThat(slots.getLast()).isEqualTo(LocalTime.of(19, 0));
        assertThat(slots).hasSize(17);
    }

    @Test
    void slotsOnExactBoundary() {
        assertThat(policy.availableSlots(store, thu(10, 0)).getFirst()).isEqualTo(LocalTime.of(10, 30));
    }

    @Test
    void slotsNotBeforeOpening() {
        assertThat(policy.availableSlots(store, thu(7, 0)).getFirst()).isEqualTo(LocalTime.of(9, 0));
    }

    @Test
    void noSlotsNearClosing() {
        assertThat(policy.availableSlots(store, thu(18, 40))).isEmpty();
    }

    @Test
    void noSlotsOnClosedDay() {
        assertThat(policy.availableSlots(store, LocalDateTime.of(2026, 12, 12, 10, 0))).isEmpty();
    }

    @Test
    void noSlotsOnHoliday() {
        assertThat(policy.availableSlots(store, LocalDateTime.of(2026, 12, 25, 10, 0))).isEmpty();
    }

    @Test
    void validateAcceptsSlotAndRejectsOffGridTime() {
        policy.validate(store, thu(10, 5), LocalTime.of(11, 0));
        assertThatThrownBy(() -> policy.validate(store, thu(10, 5), LocalTime.of(11, 15)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ReservationErrorCode.INVALID_PICKUP_TIME);
    }

    @Test
    void expiresAtTakesEarlier() {
        assertThat(policy.expiresAt(thu(10, 5), thu(11, 0))).isEqualTo(thu(10, 35));
        assertThat(policy.expiresAt(thu(10, 5), thu(10, 30))).isEqualTo(thu(10, 15));
    }

    @Test
    void delayAlertAtAddsConfiguredMinutes() {
        assertThat(policy.delayAlertAt(thu(10, 5))).isEqualTo(thu(10, 15));
    }
}
