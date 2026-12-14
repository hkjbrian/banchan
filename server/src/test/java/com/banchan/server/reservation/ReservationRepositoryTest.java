package com.banchan.server.reservation;

import com.banchan.server.menu.DailyMenu;
import com.banchan.server.menu.DailyMenuItem;
import com.banchan.server.menu.DailyMenuRepository;
import com.banchan.server.menu.MenuCategory;
import com.banchan.server.menu.MenuItem;
import com.banchan.server.menu.MenuItemRepository;
import com.banchan.server.store.Store;
import com.banchan.server.store.StoreRepository;
import com.banchan.server.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class ReservationRepositoryTest extends IntegrationTestSupport {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final LocalDateTime NOW = TODAY.atTime(10, 5);
    private static final LocalDateTime PICKUP_AT = TODAY.atTime(11, 0);

    @Autowired StoreRepository storeRepository;
    @Autowired MenuItemRepository menuItemRepository;
    @Autowired DailyMenuRepository dailyMenuRepository;
    @Autowired ReservationRepository reservationRepository;
    @Autowired TransactionTemplate tx;

    private record Fixture(Store store, DailyMenuItem japchae, DailyMenuItem anchovy) {
    }

    private Fixture fixture(String slug) {
        Store store = storeRepository.save(Store.create("반찬가게", slug, "02-000-0000",
                LocalTime.of(9, 0), LocalTime.of(19, 30), EnumSet.allOf(DayOfWeek.class)));
        MenuItem japchae = menuItemRepository.save(MenuItem.create(store, "잡채", 5_000L, MenuCategory.MAIN, 1));
        MenuItem anchovy = menuItemRepository.save(MenuItem.create(store, "멸치볶음", 3_500L, MenuCategory.STIR_FRIED, 2));
        DailyMenu menu = DailyMenu.create(store, TODAY, List.of(japchae, anchovy));
        menu.publish();
        dailyMenuRepository.save(menu);
        return new Fixture(store, menu.getItems().get(0), menu.getItems().get(1));
    }

    private Reservation reservation(Fixture f, String phone, String tokenHash) {
        return Reservation.request(f.store(), TODAY, PICKUP_AT, "김손님", phone,
                List.of(ReservationItem.of(f.japchae(), 2), ReservationItem.of(f.anchovy(), 1)),
                tokenHash, NOW, TODAY.atTime(10, 35), TODAY.atTime(10, 15));
    }

    @Test
    void savesAndLoadsWithItemsAndHistories() {
        Fixture f = fixture("reservation-round-trip");
        Long id = reservationRepository.save(reservation(f, "01012345678", "hash-round-trip")).getId();

        tx.executeWithoutResult(s -> {
            Reservation found = reservationRepository.findByIdAndStoreId(id, f.store().getId()).orElseThrow();
            assertThat(found.getStatus()).isEqualTo(ReservationStatus.REQUESTED);
            assertThat(found.getPhone()).isEqualTo("01012345678");
            assertThat(found.getPickupAt()).isEqualTo(PICKUP_AT);
            assertThat(found.getExpiresAt()).isEqualTo(TODAY.atTime(10, 35));
            assertThat(found.getDelayAlertAt()).isEqualTo(TODAY.atTime(10, 15));
            assertThat(found.getClosesAt()).isEqualTo(TODAY.atTime(19, 30));
            assertThat(found.getPrivacyConsentedAt()).isEqualTo(NOW);
            assertThat(found.getItems()).extracting(ReservationItem::getMenuName,
                            ReservationItem::getUnitPrice, ReservationItem::getRequestedQuantity)
                    .containsExactly(tuple("잡채", 5_000L, 2), tuple("멸치볶음", 3_500L, 1));
            assertThat(found.getHistories()).singleElement()
                    .extracting(ReservationStatusHistory::getToStatus).isEqualTo(ReservationStatus.REQUESTED);

            List<ReservationItem> items = found.getItems();
            found.confirm(Map.of(items.get(0).getId(), 1, items.get(1).getId(), 0), NOW.plusMinutes(3));
        });

        tx.executeWithoutResult(s -> {
            Reservation found = reservationRepository.findByAccessTokenHash("hash-round-trip").orElseThrow();
            assertThat(found.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
            assertThat(found.getItems()).extracting(ReservationItem::getConfirmedQuantity).containsExactly(1, 0);
            assertThat(found.totalPrice()).isEqualTo(5_000L);
            assertThat(found.getHistories()).extracting(ReservationStatusHistory::getToStatus,
                            ReservationStatusHistory::getActor, ReservationStatusHistory::getMemo)
                    .containsExactly(
                            tuple(ReservationStatus.REQUESTED, ActorType.CUSTOMER, null),
                            tuple(ReservationStatus.CONFIRMED, ActorType.OWNER, "잡채 2→1, 멸치볶음 1→0"));
        });
    }

    @Test
    void findByIdAndStoreIdIgnoresOtherStore() {
        Fixture mine = fixture("reservation-mine");
        Fixture other = fixture("reservation-other");
        Long id = reservationRepository.save(reservation(mine, "01012345678", "hash-mine")).getId();

        tx.executeWithoutResult(s ->
                assertThat(reservationRepository.findByIdAndStoreId(id, other.store().getId())).isEmpty());
    }

    @Test
    void accessTokenHashIsUnique() {
        Fixture f = fixture("reservation-unique-token");
        reservationRepository.saveAndFlush(reservation(f, "01012345678", "hash-dup"));

        assertThatThrownBy(() -> reservationRepository.saveAndFlush(reservation(f, "01087654321", "hash-dup")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void countsByStorePhoneAndStatuses() {
        Fixture f = fixture("reservation-count");
        Fixture other = fixture("reservation-count-other");
        String phone = "01012345678";
        reservationRepository.save(reservation(f, phone, "hash-c1"));
        saveAndThen(reservation(f, phone, "hash-c2"), r -> confirmAll(r));
        saveAndThen(reservation(f, phone, "hash-c3"), r -> r.cancelByCustomer(NOW.plusMinutes(1)));
        saveAndThen(reservation(f, phone, "hash-c4"), r -> {
            confirmAll(r);
            r.markNoShow(ActorType.SYSTEM, TODAY.atTime(19, 30));
        });
        reservationRepository.save(reservation(f, "01099998888", "hash-c5"));
        reservationRepository.save(reservation(other, phone, "hash-c6"));

        assertThat(reservationRepository.countByStoreIdAndPhoneAndStatusIn(
                f.store().getId(), phone, Set.of(ReservationStatus.REQUESTED, ReservationStatus.CONFIRMED)))
                .isEqualTo(2L);
        assertThat(reservationRepository.countByStoreIdAndPhoneAndStatus(
                f.store().getId(), phone, ReservationStatus.NO_SHOW))
                .isEqualTo(1L);
    }

    private void saveAndThen(Reservation reservation, Consumer<Reservation> change) {
        Long id = reservationRepository.save(reservation).getId();
        tx.executeWithoutResult(s -> change.accept(reservationRepository.findById(id).orElseThrow()));
    }

    private static void confirmAll(Reservation reservation) {
        Map<Long, Integer> quantities = new HashMap<>();
        reservation.getItems().forEach(item -> quantities.put(item.getId(), item.getRequestedQuantity()));
        reservation.confirm(quantities, NOW.plusMinutes(1));
    }
}
