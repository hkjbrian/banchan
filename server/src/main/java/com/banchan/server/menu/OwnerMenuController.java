package com.banchan.server.menu;

import com.banchan.server.auth.OwnerPrincipal;
import com.banchan.server.common.ApiResponse;
import com.banchan.server.menu.dto.DailyMenuRequests;
import com.banchan.server.menu.dto.DailyMenuResponse;
import com.banchan.server.menu.dto.MenuItemRequests;
import com.banchan.server.menu.dto.MenuItemResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/owner")
@RequiredArgsConstructor
public class OwnerMenuController {

    private final OwnerMenuService ownerMenuService;

    @GetMapping("/menu-items")
    public ApiResponse<List<MenuItemResponse>> listMenuItems(@AuthenticationPrincipal OwnerPrincipal principal) {
        return ApiResponse.success(ownerMenuService.listMenuItems(principal.storeId()));
    }

    @PostMapping("/menu-items")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<MenuItemResponse> createMenuItem(@AuthenticationPrincipal OwnerPrincipal principal,
                                                        @Valid @RequestBody MenuItemRequests.Create request) {
        return ApiResponse.success(ownerMenuService.createMenuItem(principal.storeId(), request));
    }

    @PatchMapping("/menu-items/{id}")
    public ApiResponse<MenuItemResponse> updateMenuItem(@AuthenticationPrincipal OwnerPrincipal principal,
                                                        @PathVariable Long id,
                                                        @Valid @RequestBody MenuItemRequests.Update request) {
        return ApiResponse.success(ownerMenuService.updateMenuItem(principal.storeId(), id, request));
    }

    @GetMapping("/daily-menus/today")
    public ApiResponse<DailyMenuResponse> getToday(@AuthenticationPrincipal OwnerPrincipal principal) {
        return ApiResponse.success(ownerMenuService.getToday(principal.storeId()));
    }

    @PostMapping("/daily-menus/today")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DailyMenuResponse> createToday(@AuthenticationPrincipal OwnerPrincipal principal,
                                                      @Valid @RequestBody DailyMenuRequests.MenuItemIds request) {
        return ApiResponse.success(ownerMenuService.createToday(principal.storeId(), request));
    }

    @PostMapping("/daily-menus/today/copy-previous")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DailyMenuResponse> copyPrevious(@AuthenticationPrincipal OwnerPrincipal principal) {
        return ApiResponse.success(ownerMenuService.copyPrevious(principal.storeId()));
    }

    @PutMapping("/daily-menus/today/items")
    public ApiResponse<DailyMenuResponse> replaceTodayItems(@AuthenticationPrincipal OwnerPrincipal principal,
                                                            @Valid @RequestBody DailyMenuRequests.MenuItemIds request) {
        return ApiResponse.success(ownerMenuService.replaceTodayItems(principal.storeId(), request));
    }

    @PostMapping("/daily-menus/today/publish")
    public ApiResponse<DailyMenuResponse> publishToday(@AuthenticationPrincipal OwnerPrincipal principal) {
        return ApiResponse.success(ownerMenuService.publishToday(principal.storeId()));
    }

    @PatchMapping("/daily-menu-items/{id}")
    public ApiResponse<DailyMenuResponse> updateSoldOut(@AuthenticationPrincipal OwnerPrincipal principal,
                                                        @PathVariable Long id,
                                                        @Valid @RequestBody DailyMenuRequests.SoldOut request) {
        return ApiResponse.success(ownerMenuService.updateSoldOut(principal.storeId(), id, request.soldOut()));
    }
}
