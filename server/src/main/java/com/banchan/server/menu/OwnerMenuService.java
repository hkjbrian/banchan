package com.banchan.server.menu;

import com.banchan.server.common.BusinessException;
import com.banchan.server.menu.dto.DailyMenuRequests;
import com.banchan.server.menu.dto.DailyMenuResponse;
import com.banchan.server.menu.dto.MenuItemRequests;
import com.banchan.server.menu.dto.MenuItemResponse;
import com.banchan.server.reservation.ReservationRepository;
import com.banchan.server.store.StoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional
public class OwnerMenuService {

    private final MenuItemRepository menuItemRepository;
    private final DailyMenuRepository dailyMenuRepository;
    private final DailyMenuItemRepository dailyMenuItemRepository;
    private final StoreRepository storeRepository;
    private final ReservationRepository reservationRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<MenuItemResponse> listMenuItems(Long storeId) {
        return menuItemRepository.findAllByStoreId(storeId).stream()
                .sorted(Comparator.comparing(MenuItem::getCategory)
                        .thenComparingInt(MenuItem::getDisplayOrder)
                        .thenComparing(MenuItem::getId))
                .map(MenuItemResponse::from)
                .toList();
    }

    public MenuItemResponse createMenuItem(Long storeId, MenuItemRequests.Create request) {
        MenuItem item = MenuItem.create(storeRepository.getReferenceById(storeId), request.name(), request.price(),
                request.category(), request.displayOrder() == null ? 0 : request.displayOrder());
        return MenuItemResponse.from(menuItemRepository.save(item));
    }

    public MenuItemResponse updateMenuItem(Long storeId, Long menuItemId, MenuItemRequests.Update request) {
        MenuItem item = findMenuItem(storeId, menuItemId);
        item.update(
                request.name() != null ? request.name() : item.getName(),
                request.price() != null ? request.price() : item.getPrice(),
                request.category() != null ? request.category() : item.getCategory(),
                request.displayOrder() != null ? request.displayOrder() : item.getDisplayOrder());
        if (request.active() != null) {
            if (request.active()) {
                item.activate();
            } else {
                item.deactivate();
            }
        }
        return MenuItemResponse.from(item);
    }

    @Transactional(readOnly = true)
    public DailyMenuResponse getToday(Long storeId) {
        return DailyMenuResponse.from(findToday(storeId));
    }

    public DailyMenuResponse createToday(Long storeId, DailyMenuRequests.MenuItemIds request) {
        LocalDate today = today();
        assertNoMenuOn(storeId, today);
        DailyMenu menu = DailyMenu.create(storeRepository.getReferenceById(storeId), today,
                findMenuItems(storeId, request.menuItemIds()));
        return DailyMenuResponse.from(dailyMenuRepository.save(menu));
    }

    public DailyMenuResponse copyPrevious(Long storeId) {
        LocalDate today = today();
        assertNoMenuOn(storeId, today);
        DailyMenu previous = dailyMenuRepository
                .findFirstByStoreIdAndMenuDateBeforeOrderByMenuDateDesc(storeId, today)
                .orElseThrow(() -> new BusinessException(MenuErrorCode.NO_PREVIOUS_DAILY_MENU));
        return DailyMenuResponse.from(dailyMenuRepository.save(DailyMenu.copyOf(previous, today)));
    }

    public DailyMenuResponse replaceTodayItems(Long storeId, DailyMenuRequests.MenuItemIds request) {
        DailyMenu menu = findToday(storeId);
        menu.replaceItems(findMenuItems(storeId, request.menuItemIds()), menuItemIdsInUse(menu));
        return DailyMenuResponse.from(menu);
    }

    public DailyMenuResponse publishToday(Long storeId) {
        DailyMenu menu = findToday(storeId);
        menu.publish();
        return DailyMenuResponse.from(menu);
    }

    public DailyMenuResponse updateSoldOut(Long storeId, Long dailyMenuItemId, boolean soldOut) {
        DailyMenuItem item = dailyMenuItemRepository.findByIdAndDailyMenuStoreId(dailyMenuItemId, storeId)
                .orElseThrow(() -> new BusinessException(MenuErrorCode.MENU_ITEM_NOT_FOUND));
        if (soldOut) {
            item.markSoldOut();
        } else {
            item.markAvailable();
        }
        return DailyMenuResponse.from(item.getDailyMenu());
    }

    /**
     * 오늘 메뉴에서 뺄 수 없는 반찬 ID: 예약(상태 무관)이 참조하는 항목. 끝난 예약도 예약 항목이
     * 오늘 메뉴 항목을 외래 키로 참조하므로, 빼면 삭제가 DB에서 실패한다. 팔지 않으려면 품절로 바꾼다.
     */
    private Set<Long> menuItemIdsInUse(DailyMenu menu) {
        return Set.copyOf(reservationRepository.findReservedMenuItemIds(menu.getId()));
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private DailyMenu findToday(Long storeId) {
        return dailyMenuRepository.findByStoreIdAndMenuDate(storeId, today())
                .orElseThrow(() -> new BusinessException(MenuErrorCode.DAILY_MENU_NOT_FOUND));
    }

    private void assertNoMenuOn(Long storeId, LocalDate date) {
        if (dailyMenuRepository.findByStoreIdAndMenuDate(storeId, date).isPresent()) {
            throw new BusinessException(MenuErrorCode.DAILY_MENU_ALREADY_EXISTS);
        }
    }

    private MenuItem findMenuItem(Long storeId, Long menuItemId) {
        return menuItemRepository.findByIdAndStoreId(menuItemId, storeId)
                .orElseThrow(() -> new BusinessException(MenuErrorCode.MENU_ITEM_NOT_FOUND));
    }

    /** 이 가게의 반찬이 아니거나 없는 ID가 하나라도 있으면 404. */
    private List<MenuItem> findMenuItems(Long storeId, List<Long> menuItemIds) {
        Set<Long> distinctIds = Set.copyOf(menuItemIds);
        List<MenuItem> found = menuItemRepository.findAllByIdInAndStoreId(distinctIds, storeId);
        if (found.size() != distinctIds.size()) {
            throw new BusinessException(MenuErrorCode.MENU_ITEM_NOT_FOUND);
        }
        return found;
    }
}
