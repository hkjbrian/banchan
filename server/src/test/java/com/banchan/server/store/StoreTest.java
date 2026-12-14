package com.banchan.server.store;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StoreTest {

    private final Store store = weekdayStore();

    static Store weekdayStore() {
        Store store = Store.create("반찬가게", "banchan-shop", "02-123-4567",
                LocalTime.of(9, 0), LocalTime.of(19, 30),
                Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY));
        store.addHoliday(LocalDate.of(2026, 12, 25));
        return store;
    }

    @Test
    void openOnWeekday() {
        assertThat(store.isOpenOn(LocalDate.of(2026, 12, 10))).isTrue();
    }

    @Test
    void closedOnWeekend() {
        assertThat(store.isOpenOn(LocalDate.of(2026, 12, 12))).isFalse();
    }

    @Test
    void closedOnHoliday() {
        assertThat(store.isOpenOn(LocalDate.of(2026, 12, 25))).isFalse();
    }

    @Test
    void closingAtUsesCloseTime() {
        assertThat(store.closingAt(LocalDate.of(2026, 12, 10)))
                .isEqualTo(LocalDateTime.of(2026, 12, 10, 19, 30));
    }

    @Test
    void rejectsInvalidSlug() {
        assertThatThrownBy(() -> Store.create("가게", "A_b", "02-1", LocalTime.of(9, 0),
                LocalTime.of(18, 0), Set.of(DayOfWeek.MONDAY)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
