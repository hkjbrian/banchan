package com.banchan.server.notification;

import com.banchan.server.menu.DailyMenu;
import com.banchan.server.menu.DailyMenuItem;
import com.banchan.server.menu.DailyMenuRepository;
import com.banchan.server.menu.MenuCategory;
import com.banchan.server.menu.MenuItem;
import com.banchan.server.menu.MenuItemRepository;
import com.banchan.server.reservation.ConfirmResult;
import com.banchan.server.reservation.RejectReason;
import com.banchan.server.reservation.Reservation;
import com.banchan.server.reservation.ReservationItem;
import com.banchan.server.reservation.ReservationRepository;
import com.banchan.server.store.Store;
import com.banchan.server.store.StoreRepository;
import com.banchan.server.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class NotificationEnqueuerTest extends IntegrationTestSupport {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
    private static final LocalDateTime PICKUP_AT = TODAY.atTime(18, 0);

    @Autowired StoreRepository storeRepository;
    @Autowired MenuItemRepository menuItemRepository;
    @Autowired DailyMenuRepository dailyMenuRepository;
    @Autowired ReservationRepository reservationRepository;
    @Autowired NotificationOutboxRepository outboxRepository;
    @Autowired NotificationEnqueuer enqueuer;
    @Autowired TransactionTemplate tx;

    private Reservation saveReservation(String slug) {
        Store store = storeRepository.save(Store.create("반찬가게", slug, "02-000-0000",
                LocalTime.of(9, 0), LocalTime.of(19, 30), EnumSet.allOf(DayOfWeek.class)));
        MenuItem japchae = menuItemRepository.save(MenuItem.create(store, "잡채", 5_000L, MenuCategory.MAIN, 1));
        MenuItem anchovy = menuItemRepository.save(MenuItem.create(store, "멸치볶음", 3_500L, MenuCategory.STIR_FRIED, 2));
        DailyMenu menu = DailyMenu.create(store, TODAY, List.of(japchae, anchovy));
        menu.publish();
        dailyMenuRepository.save(menu);
        LocalDateTime now = TODAY.atTime(12, 0);
        return reservationRepository.save(Reservation.request(store, TODAY, PICKUP_AT, "김OO", "01012345678",
                List.of(ReservationItem.of(menu.getItems().get(0), 2), ReservationItem.of(menu.getItems().get(1), 1)),
                "hash-" + slug, now, now.plusMinutes(30), now.plusMinutes(10)));
    }

    private List<NotificationOutbox> rowsOf(Long reservationId) {
        return outboxRepository.findAll().stream()
                .filter(o -> reservationId.equals(o.getReservationId())).toList();
    }

    @Test
    void receivedStoresSmsWithLink() {
        Reservation r = saveReservation("enq-received");

        tx.executeWithoutResult(s -> enqueuer.received(reservationRepository.findById(r.getId()).orElseThrow(), "tok123"));

        assertThat(rowsOf(r.getId())).singleElement().satisfies(o -> {
            assertThat(o.getType()).isEqualTo(NotificationType.CUSTOMER_RECEIVED);
            assertThat(o.getChannel()).isEqualTo(NotificationChannel.SMS);
            assertThat(o.getRecipient()).isEqualTo("01012345678");
            assertThat(o.getBody()).contains("예약 보기·취소: http://localhost:5173/r/tok123");
            assertThat(o.getStatus()).isEqualTo(NotificationStatus.PENDING);
            assertThat(o.getAttempts()).isZero();
            assertThat(o.getNextAttemptAt()).isEqualTo(clock.instant().atZone(clock.getZone()).toLocalDateTime());
            assertThat(o.getDedupKey()).isEqualTo("CUSTOMER_RECEIVED:" + r.getId());
        });
    }

    @Test
    void ownerNewReservationStoresPushToStore() {
        Reservation r = saveReservation("enq-owner");

        tx.executeWithoutResult(s -> enqueuer.ownerNewReservation(reservationRepository.findById(r.getId()).orElseThrow()));

        assertThat(rowsOf(r.getId())).singleElement().satisfies(o -> {
            assertThat(o.getChannel()).isEqualTo(NotificationChannel.OWNER_PUSH);
            assertThat(o.getRecipient()).isEqualTo(String.valueOf(o.getStoreId()));
            assertThat(o.getTitle()).isEqualTo("새 예약");
            assertThat(o.getBody()).isEqualTo("김OO · 18:00 픽업 · 반찬 2가지");
        });
    }

    @Test
    void duplicateDedupKeyIsIgnored() {
        Reservation r = saveReservation("enq-dup");
        ConfirmResult full = new ConfirmResult(false, List.of());

        tx.executeWithoutResult(s -> {
            Reservation found = reservationRepository.findById(r.getId()).orElseThrow();
            enqueuer.confirmed(found, full);
            enqueuer.confirmed(found, full);
        });
        tx.executeWithoutResult(s -> enqueuer.confirmed(reservationRepository.findById(r.getId()).orElseThrow(), full));

        assertThat(rowsOf(r.getId())).hasSize(1);
    }

    @Test
    void confirmedTwiceWithDifferentTypesCreatesOnlyOne() {
        Reservation r = saveReservation("enq-dup-types");
        ConfirmResult partial = new ConfirmResult(true, List.of(new ConfirmResult.ItemChange("잡채", 2, 1)));
        ConfirmResult full = new ConfirmResult(false, List.of());

        tx.executeWithoutResult(s -> {
            Reservation found = reservationRepository.findById(r.getId()).orElseThrow();
            enqueuer.confirmed(found, partial);
            enqueuer.confirmed(found, full);
        });

        assertThat(rowsOf(r.getId())).extracting(NotificationOutbox::getType)
                .containsExactly(NotificationType.CUSTOMER_PARTIALLY_CONFIRMED);
    }

    @Test
    void rejectedUsesReasonLabel() {
        Reservation r = saveReservation("enq-rejected");

        tx.executeWithoutResult(s -> {
            Reservation found = reservationRepository.findById(r.getId()).orElseThrow();
            found.reject(RejectReason.SOLD_OUT, TODAY.atTime(12, 1));
            enqueuer.rejected(found);
        });

        assertThat(rowsOf(r.getId())).extracting(NotificationOutbox::getType, o -> o.getBody().contains("(품절)"))
                .containsExactly(tuple(NotificationType.CUSTOMER_REJECTED, true));
    }

    @Test
    void requiresCallerTransaction() {
        Reservation r = saveReservation("enq-mandatory");
        Map<String, Reservation> holder = Map.of("r", r);

        assertThatThrownBy(() -> enqueuer.delayed(holder.get("r")))
                .isInstanceOf(IllegalTransactionStateException.class);
    }
}
