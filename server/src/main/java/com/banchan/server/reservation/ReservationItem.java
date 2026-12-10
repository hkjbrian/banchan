package com.banchan.server.reservation;

import com.banchan.server.menu.DailyMenuItem;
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
@Table(name = "reservation_item")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReservationItem {

    static final int MIN_QUANTITY = 1;
    static final int MAX_QUANTITY = 20;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reservation_id", nullable = false)
    private Reservation reservation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "daily_menu_item_id", nullable = false)
    private DailyMenuItem dailyMenuItem;

    /** 예약 시점의 반찬 이름 스냅샷. */
    @Column(name = "menu_name", nullable = false, length = 30)
    private String menuName;

    /** 예약 시점의 가격 스냅샷(오늘 메뉴 항목의 그날 가격). */
    @Column(name = "unit_price", nullable = false)
    private Long unitPrice;

    @Column(name = "requested_quantity", nullable = false)
    private int requestedQuantity;

    /** 사장님이 확인하기 전에는 null. */
    @Column(name = "confirmed_quantity")
    private Integer confirmedQuantity;

    public static ReservationItem of(DailyMenuItem dailyMenuItem, int requestedQuantity) {
        if (dailyMenuItem == null) {
            throw new IllegalArgumentException("반찬이 필요해요");
        }
        if (requestedQuantity < MIN_QUANTITY || requestedQuantity > MAX_QUANTITY) {
            throw new IllegalArgumentException("수량은 1~20개여야 해요");
        }
        ReservationItem item = new ReservationItem();
        item.dailyMenuItem = dailyMenuItem;
        item.menuName = dailyMenuItem.getMenuItem().getName();
        item.unitPrice = dailyMenuItem.getPrice();
        item.requestedQuantity = requestedQuantity;
        return item;
    }

    void attachTo(Reservation reservation) {
        this.reservation = reservation;
    }

    void confirmQuantity(int quantity) {
        this.confirmedQuantity = quantity;
    }

    public boolean isReduced() {
        return confirmedQuantity != null && confirmedQuantity < requestedQuantity;
    }

    /** 확인 전에는 요청 수량, 확인 후에는 확인 수량 기준 금액. */
    long subtotal() {
        int quantity = confirmedQuantity != null ? confirmedQuantity : requestedQuantity;
        return unitPrice * quantity;
    }
}
