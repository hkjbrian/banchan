package com.banchan.server.menu;

import com.banchan.server.store.Store;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Set;

final class MenuTestFixtures {

    private MenuTestFixtures() {
    }

    static Store store(String slug) {
        return Store.create("반찬가게", slug, "02-123-4567",
                LocalTime.of(9, 0), LocalTime.of(19, 30),
                Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY));
    }
}
