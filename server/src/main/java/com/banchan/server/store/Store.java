package com.banchan.server.store;

import com.banchan.server.common.BaseTimeEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

@Getter
@Entity
@Table(name = "store")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Store extends BaseTimeEntity {

    private static final Pattern SLUG_PATTERN = Pattern.compile("^[a-z0-9-]{3,40}$");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, unique = true, length = 40)
    private String slug;

    @Column(nullable = false, length = 20)
    private String phone;

    @Column(name = "open_time", nullable = false)
    private LocalTime openTime;

    @Column(name = "close_time", nullable = false)
    private LocalTime closeTime;

    @Convert(converter = BusinessDaysConverter.class)
    @Column(name = "business_days", nullable = false, length = 40)
    private Set<DayOfWeek> businessDays = EnumSet.noneOf(DayOfWeek.class);

    @OneToMany(mappedBy = "store", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<StoreHoliday> holidays = new ArrayList<>();

    public static Store create(String name, String slug, String phone,
                               LocalTime openTime, LocalTime closeTime, Set<DayOfWeek> businessDays) {
        if (slug == null || !SLUG_PATTERN.matcher(slug).matches()) {
            throw new IllegalArgumentException("slug는 영소문자·숫자·하이픈 3~40자여야 해요");
        }
        if (!openTime.isBefore(closeTime)) {
            throw new IllegalArgumentException("영업 시작은 마감보다 빨라야 해요");
        }
        Store store = new Store();
        store.name = name;
        store.slug = slug;
        store.phone = phone;
        store.openTime = openTime;
        store.closeTime = closeTime;
        store.businessDays = EnumSet.copyOf(businessDays);
        return store;
    }

    public void addHoliday(LocalDate date) {
        if (holidays.stream().noneMatch(h -> h.getDate().equals(date))) {
            holidays.add(new StoreHoliday(this, date));
        }
    }

    public boolean isOpenOn(LocalDate date) {
        return businessDays.contains(date.getDayOfWeek())
                && holidays.stream().noneMatch(h -> h.getDate().equals(date));
    }

    public LocalDateTime closingAt(LocalDate date) {
        return date.atTime(closeTime);
    }

    public Set<DayOfWeek> getBusinessDays() {
        return Collections.unmodifiableSet(businessDays);
    }

    public List<StoreHoliday> getHolidays() {
        return Collections.unmodifiableList(holidays);
    }
}
