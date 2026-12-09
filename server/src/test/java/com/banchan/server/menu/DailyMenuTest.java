package com.banchan.server.menu;

import com.banchan.server.common.BusinessException;
import com.banchan.server.store.Store;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DailyMenuTest {

    private static final LocalDate DAY1 = LocalDate.of(2026, 12, 10);
    private static final LocalDate DAY2 = LocalDate.of(2026, 12, 11);

    private final Store store = MenuTestFixtures.store("menu-test-shop");

    private MenuItem item(long id, String name, long price) {
        MenuItem item = MenuItem.create(store, name, price, MenuCategory.MAIN, (int) id);
        ReflectionTestUtils.setField(item, "id", id);
        return item;
    }

    @Test
    void createSkipsInactiveAndSnapshotsPrice() {
        MenuItem a = item(1, "제육볶음", 10_000L);
        MenuItem b = item(2, "계란말이", 6_000L);
        MenuItem c = item(3, "멸치볶음", 5_000L);
        c.deactivate();

        DailyMenu menu = DailyMenu.create(store, DAY1, List.of(a, b, c));
        a.update("제육볶음", 12_000L, MenuCategory.MAIN, 1);

        assertThat(menu.getItems()).hasSize(2);
        assertThat(menu.getItems()).extracting(DailyMenuItem::getMenuItem).containsExactly(a, b);
        assertThat(menu.getItems().get(0).getPrice()).isEqualTo(10_000L);
        assertThat(menu.getItems()).noneMatch(DailyMenuItem::isSoldOut);
        assertThat(menu.isPublished()).isFalse();
    }

    @Test
    void copyOfUsesCurrentPriceAndActiveOnly() {
        MenuItem a = item(1, "제육볶음", 10_000L);
        MenuItem b = item(2, "계란말이", 6_000L);
        MenuItem c = item(3, "멸치볶음", 5_000L);
        DailyMenu previous = DailyMenu.create(store, DAY1, List.of(a, b, c));

        a.update("제육볶음", 10_500L, MenuCategory.MAIN, 1);
        c.deactivate();
        DailyMenu copy = DailyMenu.copyOf(previous, DAY2);

        assertThat(copy.getMenuDate()).isEqualTo(DAY2);
        assertThat(copy.getItems()).hasSize(2);
        assertThat(copy.getItems()).extracting(DailyMenuItem::getMenuItem).containsExactly(a, b);
        assertThat(copy.getItems().get(0).getPrice()).isEqualTo(10_500L);
        assertThat(copy.isPublished()).isFalse();
    }

    @Test
    void unpublishedItemIsNotAvailable() {
        DailyMenu menu = DailyMenu.create(store, DAY1, List.of(item(1, "제육볶음", 10_000L)));

        assertThat(menu.getItems().get(0).isAvailable()).isFalse();
    }

    @Test
    void soldOutItemIsNotAvailable() {
        DailyMenu menu = DailyMenu.create(store, DAY1, List.of(item(1, "제육볶음", 10_000L)));
        menu.publish();
        DailyMenuItem dailyItem = menu.getItems().get(0);

        assertThat(dailyItem.isAvailable()).isTrue();
        dailyItem.markSoldOut();
        assertThat(dailyItem.isAvailable()).isFalse();
        dailyItem.markAvailable();
        assertThat(dailyItem.isAvailable()).isTrue();
    }

    @Test
    void replaceItemsRejectsRemovingItemInUse() {
        MenuItem a = item(1, "제육볶음", 10_000L);
        MenuItem b = item(2, "계란말이", 6_000L);
        DailyMenu menu = DailyMenu.create(store, DAY1, List.of(a, b));

        assertThatThrownBy(() -> menu.replaceItems(List.of(b), Set.of(1L)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(MenuErrorCode.DAILY_MENU_ITEM_IN_USE));
        assertThat(menu.getItems()).hasSize(2);
    }

    @Test
    void replaceItemsRemovesUnusedAndAddsNewKeepingExistingSnapshot() {
        MenuItem a = item(1, "제육볶음", 10_000L);
        MenuItem b = item(2, "계란말이", 6_000L);
        MenuItem c = item(3, "멸치볶음", 5_000L);
        DailyMenu menu = DailyMenu.create(store, DAY1, List.of(a, b));
        a.update("제육볶음", 11_000L, MenuCategory.MAIN, 1);

        menu.replaceItems(List.of(a, c), Set.of(1L));

        assertThat(menu.getItems()).extracting(DailyMenuItem::getMenuItem).containsExactly(a, c);
        assertThat(menu.getItems().get(0).getPrice()).isEqualTo(10_000L);
        assertThat(menu.getItems().get(1).getPrice()).isEqualTo(5_000L);
    }
}
