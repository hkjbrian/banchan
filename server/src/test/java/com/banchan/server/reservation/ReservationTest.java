package com.banchan.server.reservation;

import com.banchan.server.common.BusinessException;
import com.banchan.server.common.CommonErrorCode;
import com.banchan.server.common.ErrorCode;
import com.banchan.server.menu.DailyMenu;
import com.banchan.server.menu.DailyMenuItem;
import com.banchan.server.menu.MenuCategory;
import com.banchan.server.menu.MenuItem;
import com.banchan.server.reservation.ConfirmResult.ItemChange;
import com.banchan.server.store.Store;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class ReservationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final LocalDateTime NOW = TODAY.atTime(10, 5);
    private static final LocalDateTime PICKUP_AT = TODAY.atTime(11, 0);
    private static final LocalDateTime EXPIRES_AT = TODAY.atTime(10, 35);
    private static final LocalDateTime DELAY_ALERT_AT = TODAY.atTime(10, 15);
    private static final long JAPCHAE_ID = 1L;
    private static final long ANCHOVY_ID = 2L;

    private Store store;
    private DailyMenuItem japchae;
    private DailyMenuItem anchovy;

    @BeforeEach
    void setUp() {
        store = Store.create("반찬가게", "reservation-shop", "02-000-0000",
                LocalTime.of(9, 0), LocalTime.of(19, 30),
                Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY));
        DailyMenu menu = DailyMenu.create(store, TODAY, List.of(
                MenuItem.create(store, "잡채", 5_000L, MenuCategory.MAIN, 1),
                MenuItem.create(store, "멸치볶음", 3_500L, MenuCategory.STIR_FRIED, 2)));
        menu.publish();
        japchae = menu.getItems().get(0);
        anchovy = menu.getItems().get(1);
    }

    /** 잡채 2개 + 멸치볶음 1개 = 13,500원. 항목 ID는 잡채 1, 멸치볶음 2. */
    private Reservation requested() {
        Reservation reservation = Reservation.request(store, TODAY, PICKUP_AT, "김손님", "01012345678",
                List.of(ReservationItem.of(japchae, 2), ReservationItem.of(anchovy, 1)),
                "token-hash", NOW, EXPIRES_AT, DELAY_ALERT_AT);
        ReflectionTestUtils.setField(reservation.getItems().get(0), "id", JAPCHAE_ID);
        ReflectionTestUtils.setField(reservation.getItems().get(1), "id", ANCHOVY_ID);
        return reservation;
    }

    @Test
    void isCancellableAtDependsOnActiveStatusAndPickupTime() {
        Reservation reservation = requested();
        assertThat(reservation.isCancellableAt(PICKUP_AT.minusSeconds(1))).isTrue();
        assertThat(reservation.isCancellableAt(PICKUP_AT)).isFalse();
        assertThat(confirmed().isCancellableAt(NOW)).isTrue();

        Reservation cancelled = requested();
        cancelled.cancelByCustomer(NOW);
        assertThat(cancelled.isCancellableAt(NOW)).isFalse();
    }

    private Reservation confirmed() {
        Reservation reservation = requested();
        reservation.confirm(Map.of(JAPCHAE_ID, 2, ANCHOVY_ID, 1), NOW.plusMinutes(3));
        return reservation;
    }

    private static void assertError(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    @Test
    void requestStartsRequestedWithHistory() {
        Reservation reservation = requested();

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.REQUESTED);
        assertThat(reservation.getStatus().isActive()).isTrue();
        assertThat(reservation.getStore()).isSameAs(store);
        assertThat(reservation.getReservationDate()).isEqualTo(TODAY);
        assertThat(reservation.getPickupAt()).isEqualTo(PICKUP_AT);
        assertThat(reservation.getCustomerName()).isEqualTo("김손님");
        assertThat(reservation.getPhone()).isEqualTo("01012345678");
        assertThat(reservation.getAccessTokenHash()).isEqualTo("token-hash");
        assertThat(reservation.getRequestedAt()).isEqualTo(NOW);
        assertThat(reservation.getPrivacyConsentedAt()).isEqualTo(NOW);
        assertThat(reservation.getExpiresAt()).isEqualTo(EXPIRES_AT);
        assertThat(reservation.getDelayAlertAt()).isEqualTo(DELAY_ALERT_AT);
        assertThat(reservation.getClosesAt()).isEqualTo(TODAY.atTime(19, 30));
        assertThat(reservation.getConfirmedAt()).isNull();
        assertThat(reservation.getDelayAlertSentAt()).isNull();
        assertThat(reservation.getRejectReason()).isNull();

        assertThat(reservation.getItems()).extracting(ReservationItem::getMenuName,
                        ReservationItem::getUnitPrice, ReservationItem::getRequestedQuantity,
                        ReservationItem::getConfirmedQuantity)
                .containsExactly(
                        tuple("잡채", 5_000L, 2, null),
                        tuple("멸치볶음", 3_500L, 1, null));
        assertThat(reservation.getItems()).allMatch(item -> item.getReservation() == reservation);

        assertThat(reservation.getHistories()).singleElement().satisfies(h -> {
            assertThat(h.getReservation()).isSameAs(reservation);
            assertThat(h.getFromStatus()).isNull();
            assertThat(h.getToStatus()).isEqualTo(ReservationStatus.REQUESTED);
            assertThat(h.getActor()).isEqualTo(ActorType.CUSTOMER);
            assertThat(h.getChangedAt()).isEqualTo(NOW);
        });
        assertThat(reservation.totalPrice()).isEqualTo(13_500L);
    }

    @Test
    void requestSnapshotsPriceAndName() {
        Reservation reservation = requested();
        japchae.getMenuItem().update("잡채(대)", 6_000L, MenuCategory.MAIN, 1);

        assertThat(reservation.getItems().get(0).getMenuName()).isEqualTo("잡채");
        assertThat(reservation.getItems().get(0).getUnitPrice()).isEqualTo(5_000L);
    }

    @Test
    void requestRejectsQuantityOutOfRange() {
        assertThatThrownBy(() -> ReservationItem.of(japchae, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReservationItem.of(japchae, 21)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void requestRejectsBlankOrLongNameAndNoItems() {
        assertThatThrownBy(() -> Reservation.request(store, TODAY, PICKUP_AT, " ", "01012345678",
                List.of(ReservationItem.of(japchae, 1)), "h", NOW, EXPIRES_AT, DELAY_ALERT_AT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Reservation.request(store, TODAY, PICKUP_AT, "가".repeat(21), "01012345678",
                List.of(ReservationItem.of(japchae, 1)), "h", NOW, EXPIRES_AT, DELAY_ALERT_AT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Reservation.request(store, TODAY, PICKUP_AT, "김손님", "01012345678",
                List.of(), "h", NOW, EXPIRES_AT, DELAY_ALERT_AT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void requestRejectsDuplicateMenuItem() {
        assertThatThrownBy(() -> Reservation.request(store, TODAY, PICKUP_AT, "김손님", "01012345678",
                List.of(ReservationItem.of(japchae, 1), ReservationItem.of(japchae, 2)),
                "h", NOW, EXPIRES_AT, DELAY_ALERT_AT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void requestRejectsInvalidPhone() {
        assertError(() -> Reservation.request(store, TODAY, PICKUP_AT, "김손님", "0212345678",
                List.of(ReservationItem.of(japchae, 1)), "h", NOW, EXPIRES_AT, DELAY_ALERT_AT),
                CommonErrorCode.INVALID_PHONE);
    }

    @Test
    void confirmAllAsRequestedIsNotPartial() {
        Reservation reservation = requested();
        LocalDateTime at = NOW.plusMinutes(3);

        ConfirmResult result = reservation.confirm(Map.of(JAPCHAE_ID, 2, ANCHOVY_ID, 1), at);

        assertThat(result.partial()).isFalse();
        assertThat(result.changes()).isEmpty();
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(reservation.getConfirmedAt()).isEqualTo(at);
        assertThat(reservation.getItems()).extracting(ReservationItem::getConfirmedQuantity).containsExactly(2, 1);
        assertThat(reservation.getItems()).noneMatch(ReservationItem::isReduced);
        assertThat(reservation.totalPrice()).isEqualTo(13_500L);
        assertThat(reservation.getHistories()).hasSize(2);
        assertThat(reservation.getHistories().get(1)).satisfies(h -> {
            assertThat(h.getFromStatus()).isEqualTo(ReservationStatus.REQUESTED);
            assertThat(h.getToStatus()).isEqualTo(ReservationStatus.CONFIRMED);
            assertThat(h.getActor()).isEqualTo(ActorType.OWNER);
            assertThat(h.getMemo()).isNull();
            assertThat(h.getChangedAt()).isEqualTo(at);
        });
    }

    @Test
    void confirmWithReducedQuantityIsPartial() {
        Reservation reservation = requested();

        ConfirmResult result = reservation.confirm(Map.of(JAPCHAE_ID, 1, ANCHOVY_ID, 1), NOW.plusMinutes(3));

        assertThat(result.partial()).isTrue();
        assertThat(result.changes()).containsExactly(new ItemChange("잡채", 2, 1));
        assertThat(reservation.getItems().get(0).isReduced()).isTrue();
        assertThat(reservation.getItems().get(1).isReduced()).isFalse();
        assertThat(reservation.totalPrice()).isEqualTo(8_500L);
        assertThat(reservation.getHistories().get(1).getMemo()).isEqualTo("잡채 2→1");
    }

    @Test
    void confirmRemovingOneItemIsPartial() {
        Reservation reservation = requested();

        ConfirmResult result = reservation.confirm(Map.of(JAPCHAE_ID, 1, ANCHOVY_ID, 0), NOW.plusMinutes(3));

        assertThat(result.partial()).isTrue();
        assertThat(result.changes()).containsExactly(new ItemChange("잡채", 2, 1), new ItemChange("멸치볶음", 1, 0));
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(reservation.totalPrice()).isEqualTo(5_000L);
        assertThat(reservation.getHistories().get(1).getMemo()).isEqualTo("잡채 2→1, 멸치볶음 1→0");
    }

    @Test
    void confirmRemovingAllItemsFails() {
        Reservation reservation = requested();

        assertError(() -> reservation.confirm(Map.of(JAPCHAE_ID, 0, ANCHOVY_ID, 0), NOW.plusMinutes(3)),
                ReservationErrorCode.ALL_ITEMS_REMOVED);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.REQUESTED);
        assertThat(reservation.getItems()).extracting(ReservationItem::getConfirmedQuantity).containsOnlyNulls();
        assertThat(reservation.getHistories()).hasSize(1);
    }

    @Test
    void confirmAboveRequestedFails() {
        Reservation reservation = requested();

        assertError(() -> reservation.confirm(Map.of(JAPCHAE_ID, 3, ANCHOVY_ID, 1), NOW.plusMinutes(3)),
                ReservationErrorCode.INVALID_CONFIRMED_QUANTITY);
        assertError(() -> reservation.confirm(Map.of(JAPCHAE_ID, -1, ANCHOVY_ID, 1), NOW.plusMinutes(3)),
                ReservationErrorCode.INVALID_CONFIRMED_QUANTITY);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.REQUESTED);
        assertThat(reservation.getItems()).extracting(ReservationItem::getConfirmedQuantity).containsOnlyNulls();
    }

    @Test
    void confirmMissingItemFails() {
        Reservation reservation = requested();

        assertError(() -> reservation.confirm(Map.of(JAPCHAE_ID, 2), NOW.plusMinutes(3)),
                ReservationErrorCode.INVALID_CONFIRMED_QUANTITY);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.REQUESTED);
    }

    @Test
    void confirmWithUnknownItemFails() {
        Reservation reservation = requested();

        assertError(() -> reservation.confirm(Map.of(JAPCHAE_ID, 2, ANCHOVY_ID, 1, 99L, 1), NOW.plusMinutes(3)),
                ReservationErrorCode.INVALID_CONFIRMED_QUANTITY);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.REQUESTED);
    }

    @Test
    void confirmTwiceFails() {
        Reservation reservation = confirmed();

        assertError(() -> reservation.confirm(Map.of(JAPCHAE_ID, 2, ANCHOVY_ID, 1), NOW.plusMinutes(4)),
                ReservationErrorCode.INVALID_STATUS_TRANSITION);
        assertThat(reservation.getHistories()).hasSize(2);
    }

    @Test
    void cannotConfirmExpired() {
        Reservation reservation = requested();
        reservation.expire(EXPIRES_AT);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(reservation.getHistories().get(1).getActor()).isEqualTo(ActorType.SYSTEM);
        assertError(() -> reservation.confirm(Map.of(JAPCHAE_ID, 2, ANCHOVY_ID, 1), EXPIRES_AT.plusMinutes(1)),
                ReservationErrorCode.INVALID_STATUS_TRANSITION);
    }

    @Test
    void ownerCannotConfirmOrRejectOnceExpiryTimeHasCome() {
        Reservation reservation = requested();

        // 스케줄러가 아직 만료 처리하지 않았어도 만료 시각부터는 확인·거절할 수 없다.
        assertError(() -> reservation.confirm(Map.of(JAPCHAE_ID, 2, ANCHOVY_ID, 1), EXPIRES_AT),
                ReservationErrorCode.INVALID_STATUS_TRANSITION);
        assertError(() -> reservation.reject(RejectReason.SOLD_OUT, EXPIRES_AT),
                ReservationErrorCode.INVALID_STATUS_TRANSITION);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.REQUESTED);
        assertThat(reservation.getHistories()).hasSize(1);
        assertThat(reservation.getItems()).extracting(ReservationItem::getConfirmedQuantity).containsOnlyNulls();

        reservation.confirm(Map.of(JAPCHAE_ID, 2, ANCHOVY_ID, 1), EXPIRES_AT.minusSeconds(1));
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
    }

    @Test
    void cannotExpireConfirmed() {
        Reservation reservation = confirmed();

        assertError(() -> reservation.expire(EXPIRES_AT), ReservationErrorCode.INVALID_STATUS_TRANSITION);
    }

    @Test
    void rejectRecordsReason() {
        Reservation reservation = requested();

        reservation.reject(RejectReason.SOLD_OUT, NOW.plusMinutes(2));

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.REJECTED);
        assertThat(reservation.getRejectReason()).isEqualTo(RejectReason.SOLD_OUT);
        assertThat(reservation.getHistories().get(1)).satisfies(h -> {
            assertThat(h.getToStatus()).isEqualTo(ReservationStatus.REJECTED);
            assertThat(h.getActor()).isEqualTo(ActorType.OWNER);
            assertThat(h.getMemo()).isEqualTo("품절");
        });
        assertError(() -> confirmed().reject(RejectReason.OTHER, NOW.plusMinutes(5)),
                ReservationErrorCode.INVALID_STATUS_TRANSITION);
    }

    @Test
    void customerCanCancelRequestedOrConfirmedBeforePickup() {
        Reservation requested = requested();
        requested.cancelByCustomer(PICKUP_AT.minusMinutes(1));
        Reservation confirmed = confirmed();
        confirmed.cancelByCustomer(PICKUP_AT.minusMinutes(1));

        assertThat(requested.getStatus()).isEqualTo(ReservationStatus.CANCELLED);
        assertThat(confirmed.getStatus()).isEqualTo(ReservationStatus.CANCELLED);
        assertThat(confirmed.getHistories().get(2)).satisfies(h -> {
            assertThat(h.getFromStatus()).isEqualTo(ReservationStatus.CONFIRMED);
            assertThat(h.getActor()).isEqualTo(ActorType.CUSTOMER);
        });
    }

    @Test
    void customerCancelAfterPickupTimeFails() {
        Reservation reservation = confirmed();

        assertError(() -> reservation.cancelByCustomer(PICKUP_AT), ReservationErrorCode.CANCEL_TOO_LATE);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
    }

    @Test
    void customerCancelOfFinishedReservationIsInvalidTransition() {
        Reservation reservation = requested();
        reservation.reject(RejectReason.OTHER, NOW.plusMinutes(1));

        assertError(() -> reservation.cancelByCustomer(NOW.plusMinutes(2)),
                ReservationErrorCode.INVALID_STATUS_TRANSITION);
    }

    @Test
    void pickedUpIsTerminal() {
        Reservation reservation = confirmed();

        reservation.markPickedUp(PICKUP_AT);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.PICKED_UP);
        assertThat(reservation.getStatus().isActive()).isFalse();
        assertThat(reservation.getHistories().get(2).getActor()).isEqualTo(ActorType.OWNER);
        assertError(() -> reservation.cancelByCustomer(PICKUP_AT.minusMinutes(10)),
                ReservationErrorCode.INVALID_STATUS_TRANSITION);
        assertError(() -> reservation.markNoShow(ActorType.SYSTEM, TODAY.atTime(19, 30)),
                ReservationErrorCode.INVALID_STATUS_TRANSITION);
        assertError(() -> reservation.markPickedUp(PICKUP_AT.plusMinutes(1)),
                ReservationErrorCode.INVALID_STATUS_TRANSITION);
    }

    @Test
    void cannotPickUpBeforeConfirm() {
        assertError(() -> requested().markPickedUp(PICKUP_AT), ReservationErrorCode.INVALID_STATUS_TRANSITION);
    }

    @Test
    void noShowOnlyFromConfirmedWithGivenActor() {
        Reservation reservation = confirmed();

        reservation.markNoShow(ActorType.SYSTEM, TODAY.atTime(19, 30));

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.NO_SHOW);
        assertThat(reservation.getHistories().get(2).getActor()).isEqualTo(ActorType.SYSTEM);
        assertError(() -> requested().markNoShow(ActorType.OWNER, NOW), ReservationErrorCode.INVALID_STATUS_TRANSITION);
    }

    @Test
    void markDelayAlertSentRecordsTime() {
        Reservation reservation = requested();

        reservation.markDelayAlertSent(DELAY_ALERT_AT);

        assertThat(reservation.getDelayAlertSentAt()).isEqualTo(DELAY_ALERT_AT);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.REQUESTED);
        assertThat(reservation.getHistories()).hasSize(1);
    }

    @Test
    void eraseKeepsStatusButRemovesPhone() {
        Reservation reservation = confirmed();
        reservation.markPickedUp(PICKUP_AT);

        reservation.erasePersonalInfo();

        assertThat(reservation.getPhone()).isNull();
        assertThat(reservation.getCustomerName()).isEqualTo("(삭제됨)");
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.PICKED_UP);
        assertThat(reservation.totalPrice()).isEqualTo(13_500L);
        assertThat(reservation.getHistories()).hasSize(3);
    }

    @Test
    void statusLabelsAndActiveness() {
        assertThat(ReservationStatus.REQUESTED.getLabel()).isEqualTo("접수됨");
        assertThat(ReservationStatus.NO_SHOW.getLabel()).isEqualTo("안 옴");
        assertThat(ReservationStatus.values()).filteredOn(ReservationStatus::isActive)
                .containsExactlyInAnyOrder(ReservationStatus.REQUESTED, ReservationStatus.CONFIRMED);
        assertThat(RejectReason.TIME_UNAVAILABLE.getLabel()).isEqualTo("그 시간에는 어려워요");
    }
}
