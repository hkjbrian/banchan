package com.banchan.server.menu.dto;

import com.banchan.server.menu.MenuCategory;
import com.banchan.server.menu.MenuItem;

public record MenuItemResponse(Long id, String name, Long price, MenuCategory category, String categoryLabel,
                               int displayOrder, boolean active) {

    public static MenuItemResponse from(MenuItem item) {
        return new MenuItemResponse(item.getId(), item.getName(), item.getPrice(), item.getCategory(),
                item.getCategory().getLabel(), item.getDisplayOrder(), item.isActive());
    }
}
