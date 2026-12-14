package com.banchan.server.menu.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

public final class DailyMenuRequests {

    private DailyMenuRequests() {
    }

    public record MenuItemIds(@NotNull List<@NotNull Long> menuItemIds) {
    }

    public record SoldOut(@NotNull Boolean soldOut) {
    }
}
