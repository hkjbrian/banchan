package com.banchan.server.store;

import com.banchan.server.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class StoreRepositoryTest extends IntegrationTestSupport {

    @Autowired StoreRepository storeRepository;
    @Autowired TransactionTemplate tx;

    @Test
    void savesAndFindsBySlugWithHolidaysAndBusinessDays() {
        Store store = Store.create("반찬가게", "round-trip-shop", "02-123-4567",
                LocalTime.of(9, 0), LocalTime.of(19, 30),
                Set.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));
        store.addHoliday(LocalDate.of(2026, 12, 25));
        storeRepository.save(store);

        tx.executeWithoutResult(s -> {
            Store found = storeRepository.findBySlug("round-trip-shop").orElseThrow();
            assertThat(found.getName()).isEqualTo("반찬가게");
            assertThat(found.getOpenTime()).isEqualTo(LocalTime.of(9, 0));
            assertThat(found.getCloseTime()).isEqualTo(LocalTime.of(19, 30));
            assertThat(found.getBusinessDays()).containsExactlyInAnyOrder(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
            assertThat(found.getHolidays()).extracting(StoreHoliday::getDate)
                    .containsExactly(LocalDate.of(2026, 12, 25));
            assertThat(found.isOpenOn(LocalDate.of(2026, 12, 25))).isFalse();
        });
    }

    @Test
    void returnsEmptyForUnknownSlug() {
        assertThat(storeRepository.findBySlug("no-such-shop")).isEmpty();
    }
}
