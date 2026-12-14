package com.banchan.server.menu;

import com.banchan.server.common.BaseTimeEntity;
import com.banchan.server.store.Store;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
@Table(name = "menu_item")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MenuItem extends BaseTimeEntity {

    private static final int MAX_NAME_LENGTH = 30;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Column(nullable = false, length = MAX_NAME_LENGTH)
    private String name;

    @Column(nullable = false)
    private Long price;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MenuCategory category;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(nullable = false)
    private boolean active = true;

    public static MenuItem create(Store store, String name, Long price, MenuCategory category, int displayOrder) {
        MenuItem item = new MenuItem();
        item.store = store;
        item.apply(name, price, category, displayOrder);
        return item;
    }

    public void update(String name, Long price, MenuCategory category, int displayOrder) {
        apply(name, price, category, displayOrder);
    }

    public void activate() {
        this.active = true;
    }

    public void deactivate() {
        this.active = false;
    }

    private void apply(String name, Long price, MenuCategory category, int displayOrder) {
        if (name == null || name.isBlank() || name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("반찬 이름은 1~30자여야 해요");
        }
        if (price == null || price <= 0) {
            throw new IllegalArgumentException("가격은 0원보다 커야 해요");
        }
        if (category == null) {
            throw new IllegalArgumentException("분류가 필요해요");
        }
        this.name = name;
        this.price = price;
        this.category = category;
        this.displayOrder = displayOrder;
    }
}
