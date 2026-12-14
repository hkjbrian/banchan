package com.banchan.server.reservation;

import com.banchan.server.menu.DailyMenu;
import com.banchan.server.menu.DailyMenuItem;
import com.banchan.server.menu.DailyMenuRepository;
import com.banchan.server.menu.MenuCategory;
import com.banchan.server.menu.MenuItem;
import com.banchan.server.menu.MenuItemRepository;
import com.banchan.server.notification.NotificationChannel;
import com.banchan.server.notification.NotificationOutbox;
import com.banchan.server.notification.NotificationOutboxRepository;
import com.banchan.server.notification.NotificationType;
import com.banchan.server.store.Store;
import com.banchan.server.store.StoreRepository;
import com.banchan.server.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 오늘 2026-12-10, 보관 90일 → 기준일 2026-09-11. 예약일이 기준일보다 앞선 예약만 파기한다. */
class PrivacyPurgeSchedulerTest extends IntegrationTestSupport {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final LocalDate PURGED_DATE = LocalDate.of(2026, 9, 10);
    private static final LocalDate KEPT_DATE = LocalDate.of(2026, 9, 11);

    @Autowired StoreRepository storeRepository;
    @Autowired MenuItemRepository menuItemRepository;
    @Autowired DailyMenuRepository dailyMenuRepository;
    @Autowired ReservationRepository reservationRepository;
    @Autowired NotificationOutboxRepository outboxRepository;
    @Autowired PrivacyPurgeScheduler scheduler;
    @Autowired PrivacyPurgeBatch batch;
    @Autowired TransactionTemplate tx;

    private Store store;
    private DailyMenuItem japchae;

    @BeforeEach
    void setUp() {
        clock.setNow(TODAY.atTime(3, 0));
        store = storeRepository.save(Store.create("반찬가게", "purge-" + UUID.randomUUID().toString().substring(0, 8),
                "02-000-0000", LocalTime.of(9, 0), LocalTime.of(19, 30), EnumSet.allOf(DayOfWeek.class)));
        MenuItem item = menuItemRepository.save(MenuItem.create(store, "잡채", 5_000L, MenuCategory.MAIN, 1));
        DailyMenu menu = DailyMenu.create(store, PURGED_DATE, List.of(item));
        menu.publish();
        dailyMenuRepository.save(menu);
        japchae = menu.getItems().get(0);
    }

    private Long reservationOn(LocalDate date, String phone) {
        LocalDateTime pickup = date.atTime(11, 0);
        Reservation r = Reservation.request(store, date, pickup, "김손님", phone,
                List.of(ReservationItem.of(japchae, 2)), "hash-" + UUID.randomUUID(),
                date.atTime(10, 5), date.atTime(10, 35), date.atTime(10, 15));
        return reservationRepository.save(r).getId();
    }

    private void outbox(Long reservationId, NotificationChannel channel, String recipient, String title, String body) {
        outboxRepository.save(NotificationOutbox.create(NotificationType.CUSTOMER_RECEIVED, channel, store.getId(),
                reservationId, recipient, title, body, TODAY.atTime(0, 0)));
    }

    @Test
    void purgesOlderThanRetention() {
        Long old = reservationOn(PURGED_DATE, "01011112222");
        Long recent = reservationOn(KEPT_DATE, "01033334444");

        scheduler.purge();

        Reservation purged = reservationRepository.findById(old).orElseThrow();
        assertThat(purged.getPhone()).isNull();
        assertThat(purged.getCustomerName()).isEqualTo("(삭제됨)");
        Reservation kept = reservationRepository.findById(recent).orElseThrow();
        assertThat(kept.getPhone()).isEqualTo("01033334444");
        assertThat(kept.getCustomerName()).isEqualTo("김손님");
    }

    @Test
    void purgeAlsoClearsOutbox() {
        Long old = reservationOn(PURGED_DATE, "01011112222");
        Long recent = reservationOn(KEPT_DATE, "01033334444");
        outbox(old, NotificationChannel.SMS, "01011112222", null, "김손님님 예약이 접수되었습니다");
        outbox(recent, NotificationChannel.SMS, "01033334444", null, "김손님님 예약이 접수되었습니다");
        outboxRepository.save(NotificationOutbox.create(NotificationType.OWNER_NEW_RESERVATION,
                NotificationChannel.OWNER_PUSH, store.getId(), old, String.valueOf(store.getId()),
                "새 예약", "김손님님 잡채 2개", TODAY.atTime(0, 0)));

        scheduler.purge();

        List<NotificationOutbox> oldRows = outboxRepository.findAll().stream()
                .filter(o -> o.getReservationId().equals(old)).toList();
        assertThat(oldRows).hasSize(2).allSatisfy(o -> {
            assertThat(o.getRecipient()).isEqualTo("(삭제됨)");
            assertThat(o.getBody()).isEqualTo("(삭제됨)");
        });
        assertThat(oldRows).extracting(NotificationOutbox::getTitle).containsExactlyInAnyOrder(null, "(삭제됨)");
        NotificationOutbox recentRow = outboxRepository.findAll().stream()
                .filter(o -> o.getReservationId().equals(recent)).findFirst().orElseThrow();
        assertThat(recentRow.getRecipient()).isEqualTo("01033334444");
        assertThat(recentRow.getBody()).contains("김손님");
    }

    @Test
    void purgeKeepsStatusAndPrice() {
        Long old = reservationOn(PURGED_DATE, "01011112222");

        scheduler.purge();

        tx.executeWithoutResult(s -> {
            Reservation r = reservationRepository.findById(old).orElseThrow();
            assertThat(r.getStatus()).isEqualTo(ReservationStatus.REQUESTED);
            assertThat(r.getReservationDate()).isEqualTo(PURGED_DATE);
            assertThat(r.getItems()).singleElement().satisfies(i -> {
                assertThat(i.getMenuName()).isEqualTo("잡채");
                assertThat(i.getUnitPrice()).isEqualTo(5_000L);
                assertThat(i.getRequestedQuantity()).isEqualTo(2);
            });
            assertThat(r.getHistories()).hasSize(1);
        });
    }

    @Test
    void purgeIsRepeatableAndBatchesRespectSize() {
        Long a = reservationOn(PURGED_DATE, "01011112222");
        Long b = reservationOn(PURGED_DATE.minusDays(1), "01011113333");
        Long c = reservationOn(PURGED_DATE.minusDays(2), "01011114444");
        LocalDate cutoff = KEPT_DATE;

        int first = batch.purgeBatch(cutoff, 2);
        int second = batch.purgeBatch(cutoff, 2);
        int third = batch.purgeBatch(cutoff, 2);

        assertThat(first).isEqualTo(2);
        assertThat(second).isEqualTo(1);
        assertThat(third).isZero();
        assertThat(List.of(a, b, c)).allSatisfy(id ->
                assertThat(reservationRepository.findById(id).orElseThrow().getPhone()).isNull());

        scheduler.purge(); // 이미 파기된 행은 다시 건드리지 않는다
        assertThat(reservationRepository.findById(a).orElseThrow().getCustomerName()).isEqualTo("(삭제됨)");
    }
}
