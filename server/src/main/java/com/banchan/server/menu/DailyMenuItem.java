package com.banchan.server.menu;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "daily_menu_item")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DailyMenuItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "daily_menu_id", nullable = false)
    private DailyMenu dailyMenu;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "menu_item_id", nullable = false)
    private MenuItem menuItem;

    /** 메뉴에 올린 시점의 가격 스냅샷. */
    @Column(nullable = false)
    private Long price;

    @Column(name = "sold_out", nullable = false)
    private boolean soldOut;

    DailyMenuItem(DailyMenu dailyMenu, MenuItem menuItem) {
        this.dailyMenu = dailyMenu;
        this.menuItem = menuItem;
        this.price = menuItem.getPrice();
        this.soldOut = false;
    }

    public void markSoldOut() {
        this.soldOut = true;
    }

    public void markAvailable() {
        this.soldOut = false;
    }

    /** 팔 수 있는지 판단하는 유일한 곳. */
    public boolean isAvailable() {
        return dailyMenu.isPublished() && !soldOut;
    }
}
