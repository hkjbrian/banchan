package com.banchan.server.menu;

import com.banchan.server.common.BaseTimeEntity;
import com.banchan.server.common.BusinessException;
import com.banchan.server.store.Store;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Getter
@Entity
@Table(name = "daily_menu",
        uniqueConstraints = @UniqueConstraint(name = "uk_daily_menu_store_date", columnNames = {"store_id", "menu_date"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DailyMenu extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Column(name = "menu_date", nullable = false)
    private LocalDate menuDate;

    @Column(nullable = false)
    private boolean published;

    @OneToMany(mappedBy = "dailyMenu", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<DailyMenuItem> items = new ArrayList<>();

    /** 비활성 반찬은 제외하고, 가격은 이 시점의 MenuItem.price를 복사한다. */
    public static DailyMenu create(Store store, LocalDate menuDate, List<MenuItem> menuItems) {
        DailyMenu menu = new DailyMenu();
        menu.store = store;
        menu.menuDate = menuDate;
        menuItems.stream()
                .filter(MenuItem::isActive)
                .forEach(menuItem -> menu.items.add(new DailyMenuItem(menu, menuItem)));
        return menu;
    }

    /** 이전 메뉴의 반찬 중 지금 활성인 것만, 현재 가격으로 새 날짜 메뉴를 만든다. */
    public static DailyMenu copyOf(DailyMenu previous, LocalDate menuDate) {
        List<MenuItem> menuItems = previous.items.stream().map(DailyMenuItem::getMenuItem).toList();
        return create(previous.store, menuDate, menuItems);
    }

    public void publish() {
        this.published = true;
    }

    /**
     * 목록에 없는 기존 항목은 제거하고 새 반찬은 추가한다. 이미 있는 항목은 그대로 둔다(가격 스냅샷 유지).
     * 예약이 걸린 반찬({@code menuItemIdsInUse})을 빼려 하면 예외.
     */
    public void replaceItems(List<MenuItem> menuItems, Set<Long> menuItemIdsInUse) {
        Set<Long> requestedIds = new java.util.HashSet<>();
        menuItems.forEach(m -> requestedIds.add(m.getId()));

        boolean removingInUse = items.stream()
                .filter(item -> !requestedIds.contains(item.getMenuItem().getId()))
                .anyMatch(item -> menuItemIdsInUse.contains(item.getMenuItem().getId()));
        if (removingInUse) {
            throw new BusinessException(MenuErrorCode.DAILY_MENU_ITEM_IN_USE);
        }

        items.removeIf(item -> !requestedIds.contains(item.getMenuItem().getId()));

        Set<Long> existingIds = new java.util.HashSet<>();
        items.forEach(item -> existingIds.add(item.getMenuItem().getId()));
        menuItems.stream()
                .filter(MenuItem::isActive)
                .filter(m -> !existingIds.contains(m.getId()))
                .forEach(m -> items.add(new DailyMenuItem(this, m)));
    }

    public Optional<DailyMenuItem> findItem(Long dailyMenuItemId) {
        return items.stream().filter(item -> dailyMenuItemId.equals(item.getId())).findFirst();
    }

    public List<DailyMenuItem> getItems() {
        return Collections.unmodifiableList(items);
    }
}
