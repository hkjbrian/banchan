package com.banchan.server.menu.dto;

import com.banchan.server.menu.DailyMenu;
import com.banchan.server.menu.DailyMenuItem;
import com.banchan.server.menu.MenuCategory;
import com.banchan.server.menu.MenuItem;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

public record DailyMenuResponse(Long id, LocalDate menuDate, boolean published, List<Item> items) {

    private static final Comparator<DailyMenuItem> DISPLAY_ORDER = Comparator
            .comparing((DailyMenuItem i) -> i.getMenuItem().getCategory())
            .thenComparingInt(i -> i.getMenuItem().getDisplayOrder())
            .thenComparing(i -> i.getMenuItem().getId());

    public record Item(Long id, Long menuItemId, String name, MenuCategory category, String categoryLabel,
                       Long price, boolean soldOut) {

        static Item from(DailyMenuItem item) {
            MenuItem menuItem = item.getMenuItem();
            return new Item(item.getId(), menuItem.getId(), menuItem.getName(), menuItem.getCategory(),
                    menuItem.getCategory().getLabel(), item.getPrice(), item.isSoldOut());
        }
    }

    /** 분류 순서(enum 선언 순) → displayOrder → id 순으로 정렬한다. */
    public static DailyMenuResponse from(DailyMenu menu) {
        List<Item> items = menu.getItems().stream().sorted(DISPLAY_ORDER).map(Item::from).toList();
        return new DailyMenuResponse(menu.getId(), menu.getMenuDate(), menu.isPublished(), items);
    }
}
