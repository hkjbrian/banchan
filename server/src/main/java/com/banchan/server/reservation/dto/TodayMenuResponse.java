package com.banchan.server.reservation.dto;

import com.banchan.server.menu.DailyMenuItem;
import com.banchan.server.menu.MenuCategory;
import com.banchan.server.store.Store;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public record TodayMenuResponse(
        StoreInfo store,
        boolean openToday,
        boolean menuPublished,
        List<CategoryGroup> categories,
        List<String> pickupSlots
) {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    public record StoreInfo(String name, String phone, String openTime, String closeTime) {

        static StoreInfo of(Store store) {
            return new StoreInfo(store.getName(), store.getPhone(),
                    HH_MM.format(store.getOpenTime()), HH_MM.format(store.getCloseTime()));
        }
    }

    public record CategoryGroup(MenuCategory category, String label, List<Item> items) {
    }

    public record Item(Long dailyMenuItemId, String name, long price, boolean soldOut) {
    }

    /** 영업일이 아니거나 메뉴가 공개 전이면 목록은 비운다. */
    public static TodayMenuResponse empty(Store store, boolean openToday) {
        return new TodayMenuResponse(StoreInfo.of(store), openToday, false, List.of(), List.of());
    }

    public static TodayMenuResponse published(Store store, List<DailyMenuItem> items, List<LocalTime> slots) {
        // enum 선언 순서 → 분류 순서, 분류 안에서는 displayOrder, id 순.
        Map<MenuCategory, List<Item>> grouped = items.stream()
                .sorted(Comparator.comparingInt((DailyMenuItem i) -> i.getMenuItem().getDisplayOrder())
                        .thenComparing(DailyMenuItem::getId))
                .collect(Collectors.groupingBy(i -> i.getMenuItem().getCategory(),
                        () -> new EnumMap<>(MenuCategory.class),
                        Collectors.mapping(i -> new Item(i.getId(), i.getMenuItem().getName(), i.getPrice(), i.isSoldOut()),
                                Collectors.toList())));
        List<CategoryGroup> categories = grouped.entrySet().stream()
                .map(e -> new CategoryGroup(e.getKey(), e.getKey().getLabel(), e.getValue()))
                .toList();
        return new TodayMenuResponse(StoreInfo.of(store), true, true, categories,
                slots.stream().map(HH_MM::format).toList());
    }
}
