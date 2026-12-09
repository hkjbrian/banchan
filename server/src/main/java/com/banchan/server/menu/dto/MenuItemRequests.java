package com.banchan.server.menu.dto;

import com.banchan.server.menu.MenuCategory;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class MenuItemRequests {

    private MenuItemRequests() {
    }

    public record Create(
            @NotBlank @Size(max = 30) String name,
            @NotNull @Positive Long price,
            @NotNull MenuCategory category,
            @Min(0) Integer displayOrder) {
    }

    /** 보낸 필드만 바꾼다. */
    public record Update(
            @Pattern(regexp = ".*\\S.*") @Size(max = 30) String name,
            @Positive Long price,
            MenuCategory category,
            @Min(0) Integer displayOrder,
            Boolean active) {
    }
}
