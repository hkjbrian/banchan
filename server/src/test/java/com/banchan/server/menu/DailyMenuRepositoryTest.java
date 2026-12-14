package com.banchan.server.menu;

import com.banchan.server.store.Store;
import com.banchan.server.store.StoreRepository;
import com.banchan.server.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DailyMenuRepositoryTest extends IntegrationTestSupport {

    @Autowired StoreRepository storeRepository;
    @Autowired MenuItemRepository menuItemRepository;
    @Autowired DailyMenuRepository dailyMenuRepository;

    private Store newStore(String slug) {
        return storeRepository.save(MenuTestFixtures.store(slug));
    }

    @Test
    void sameStoreAndDateTwiceViolatesUniqueness() {
        Store store = newStore("dup-menu-shop");
        MenuItem item = menuItemRepository.save(MenuItem.create(store, "제육볶음", 10_000L, MenuCategory.MAIN, 1));
        LocalDate date = LocalDate.of(2026, 12, 10);
        dailyMenuRepository.saveAndFlush(DailyMenu.create(store, date, List.of(item)));

        assertThatThrownBy(() -> dailyMenuRepository.saveAndFlush(DailyMenu.create(store, date, List.of(item))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findsByDateAndPreviousMenu() {
        Store store = newStore("prev-menu-shop");
        MenuItem item = menuItemRepository.save(MenuItem.create(store, "제육볶음", 10_000L, MenuCategory.MAIN, 1));
        dailyMenuRepository.save(DailyMenu.create(store, LocalDate.of(2026, 12, 8), List.of(item)));
        dailyMenuRepository.save(DailyMenu.create(store, LocalDate.of(2026, 12, 9), List.of(item)));

        assertThat(dailyMenuRepository.findByStoreIdAndMenuDate(store.getId(), LocalDate.of(2026, 12, 9))).isPresent();
        assertThat(dailyMenuRepository.findFirstByStoreIdAndMenuDateBeforeOrderByMenuDateDesc(
                store.getId(), LocalDate.of(2026, 12, 10)).orElseThrow().getMenuDate())
                .isEqualTo(LocalDate.of(2026, 12, 9));
        assertThat(dailyMenuRepository.findFirstByStoreIdAndMenuDateBeforeOrderByMenuDateDesc(
                store.getId(), LocalDate.of(2026, 12, 8))).isEmpty();
    }
}
