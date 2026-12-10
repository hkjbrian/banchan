package com.banchan.server.reservation;

import com.banchan.server.menu.DailyMenu;
import com.banchan.server.menu.DailyMenuItem;
import com.banchan.server.menu.DailyMenuRepository;
import com.banchan.server.menu.MenuCategory;
import com.banchan.server.menu.MenuItem;
import com.banchan.server.menu.MenuItemRepository;
import com.banchan.server.notification.NotificationOutbox;
import com.banchan.server.notification.NotificationOutboxRepository;
import com.banchan.server.notification.NotificationType;
import com.banchan.server.reservation.dto.ConfirmReservationRequest;
import com.banchan.server.reservation.dto.CreateReservationRequest;
import com.banchan.server.store.Store;
import com.banchan.server.store.StoreRepository;
import com.banchan.server.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

/** 접수 10:05, 픽업 11:00 → expiresAt 10:35, delayAlertAt 10:15, 가게 마감 19:30. */
class ReservationRuleServiceTest extends IntegrationTestSupport {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10); // 목요일
    private static final LocalDateTime RECEIVED = TODAY.atTime(10, 5);

    @Autowired StoreRepository storeRepository;
    @Autowired MenuItemRepository menuItemRepository;
    @Autowired DailyMenuRepository dailyMenuRepository;
    @Autowired ReservationRepository reservationRepository;
    @Autowired NotificationOutboxRepository outboxRepository;
    @Autowired CustomerReservationService customerReservationService;
    @Autowired OwnerReservationService ownerReservationService;
    @Autowired ReservationRuleScheduler scheduler;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @MockitoSpyBean ReservationRuleService ruleService;

    @Value("${app.scheduler.enabled}") boolean schedulerEnabled;

    private Store store;
    private DailyMenuItem japchae;

    @BeforeEach
    void setUp() {
        // 다른 테스트가 남긴 예약이 이번 실행의 100건 한도를 차지하지 않도록 치운다.
        jdbc.update("update reservation set status = 'CANCELLED' where status in ('REQUESTED', 'CONFIRMED', 'PARTIALLY_CONFIRMED')");
        clock.setNow(RECEIVED);
        store = storeRepository.save(Store.create("반찬가게", "rule-" + UUID.randomUUID().toString().substring(0, 8),
                "02-000-0000", LocalTime.of(9, 0), LocalTime.of(19, 30),
                java.util.EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)));
        MenuItem item = menuItemRepository.save(MenuItem.create(store, "잡채", 5_000L, MenuCategory.MAIN, 1));
        DailyMenu menu = DailyMenu.create(store, TODAY, List.of(item));
        menu.publish();
        dailyMenuRepository.save(menu);
        japchae = menu.getItems().get(0);
    }

    private Long reserve(String phone) {
        String token = customerReservationService.create(store.getSlug(),
                new CreateReservationRequest("김손님", phone, "11:00",
                        List.of(new CreateReservationRequest.Line(japchae.getId(), 1)), true)).reservationToken();
        return reservationRepository.findWithItemsByAccessTokenHash(AccessTokens.hash(token)).orElseThrow().getId();
    }

    private void ownerConfirm(Long id) {
        List<ConfirmReservationRequest.Line> lines = tx.execute(s -> reservationRepository.findById(id).orElseThrow()
                .getItems().stream()
                .map(i -> new ConfirmReservationRequest.Line(i.getId(), i.getRequestedQuantity())).toList());
        ownerReservationService.confirm(store.getId(), id, new ConfirmReservationRequest(lines, null));
    }

    private ReservationStatus statusOf(Long id) {
        return reservationRepository.findById(id).orElseThrow().getStatus();
    }

    private List<NotificationType> outboxTypes(Long id) {
        return outboxRepository.findAll().stream()
                .filter(o -> o.getReservationId().equals(id))
                .map(NotificationOutbox::getType).toList();
    }

    private void at(int hour, int minute) {
        clock.setNow(TODAY.atTime(hour, minute));
    }

    @Test
    void schedulerIsOffInTests() {
        assertThat(schedulerEnabled).isFalse();
    }

    @Test
    void delayAlertAtTenMinutes() {
        Long id = reserve("01000000001");
        at(10, 14);
        scheduler.runOnce();
        assertThat(outboxTypes(id)).containsExactly(NotificationType.CUSTOMER_RECEIVED, NotificationType.OWNER_NEW_RESERVATION);

        at(10, 15);
        scheduler.runOnce();
        assertThat(outboxTypes(id)).containsExactlyInAnyOrder(NotificationType.CUSTOMER_RECEIVED,
                NotificationType.OWNER_NEW_RESERVATION, NotificationType.CUSTOMER_DELAYED,
                NotificationType.OWNER_DELAY_REMINDER);
        assertThat(reservationRepository.findById(id).orElseThrow().getDelayAlertSentAt()).isEqualTo(TODAY.atTime(10, 15));

        at(10, 16);
        scheduler.runOnce();
        assertThat(outboxTypes(id)).hasSize(4);
        assertThat(statusOf(id)).isEqualTo(ReservationStatus.REQUESTED);
    }

    @Test
    void noDelayAlertIfConfirmed() {
        Long id = reserve("01000000001");
        at(10, 10);
        ownerConfirm(id);
        at(10, 15);
        scheduler.runOnce();
        assertThat(outboxTypes(id)).doesNotContain(NotificationType.CUSTOMER_DELAYED, NotificationType.OWNER_DELAY_REMINDER);
    }

    @Test
    void confirmedMeanwhileIsSkippedSilentlyUnderLock() {
        Long id = reserve("01000000001");
        at(10, 10);
        ownerConfirm(id);
        at(10, 15);
        // 조회 이후에 확인된 상황: 서비스가 잠그고 다시 읽어 조용히 건너뛴다.
        ruleService.sendDelayAlert(id);
        ruleService.expire(id);
        assertThat(statusOf(id)).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(outboxTypes(id)).doesNotContain(NotificationType.CUSTOMER_DELAYED, NotificationType.CUSTOMER_EXPIRED);
    }

    @Test
    void expiresAtExpiresAt() {
        Long id = reserve("01000000001");
        at(10, 34);
        scheduler.runOnce();
        assertThat(statusOf(id)).isEqualTo(ReservationStatus.REQUESTED);

        at(10, 35);
        scheduler.runOnce();
        assertThat(statusOf(id)).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(outboxTypes(id)).contains(NotificationType.CUSTOMER_EXPIRED);
    }

    @Test
    void expiredReservationGetsOnlyExpiredMessageWhenBothAreDue() {
        Long id = reserve("01000000001");
        at(10, 40); // 지연 안내(10:15)와 만료(10:35)가 모두 지난 뒤 처음 도는 실행
        scheduler.runOnce();
        assertThat(statusOf(id)).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(outboxTypes(id)).contains(NotificationType.CUSTOMER_EXPIRED)
                .doesNotContain(NotificationType.CUSTOMER_DELAYED, NotificationType.OWNER_DELAY_REMINDER);
    }

    @Test
    void confirmedIsNotExpired() {
        Long id = reserve("01000000001");
        at(10, 10);
        ownerConfirm(id);
        at(10, 35);
        scheduler.runOnce();
        assertThat(statusOf(id)).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(outboxTypes(id)).doesNotContain(NotificationType.CUSTOMER_EXPIRED);
    }

    @Test
    void noShowAtClosing() {
        Long id = reserve("01000000001");
        at(10, 10);
        ownerConfirm(id);
        List<NotificationType> before = outboxTypes(id);

        at(19, 29);
        scheduler.runOnce();
        assertThat(statusOf(id)).isEqualTo(ReservationStatus.CONFIRMED);

        at(19, 30);
        scheduler.runOnce();
        assertThat(statusOf(id)).isEqualTo(ReservationStatus.NO_SHOW);
        assertThat(outboxTypes(id)).containsExactlyInAnyOrderElementsOf(before); // 손님 문자 없음
        Reservation reservation = tx.execute(s -> {
            Reservation r = reservationRepository.findById(id).orElseThrow();
            r.getHistories().size();
            return r;
        });
        assertThat(reservation.getHistories()).last().extracting(ReservationStatusHistory::getActor)
                .isEqualTo(ActorType.SYSTEM);
    }

    @Test
    void pickedUpIsNotMarkedNoShow() {
        Long id = reserve("01000000001");
        at(10, 10);
        ownerConfirm(id);
        at(11, 5);
        ownerReservationService.markPickedUp(store.getId(), id);
        at(19, 30);
        scheduler.runOnce();
        assertThat(statusOf(id)).isEqualTo(ReservationStatus.PICKED_UP);
    }

    @Test
    void oneFailureDoesNotStopOthers() {
        Long first = reserve("01000000001");
        Long broken = reserve("01000000002");
        Long last = reserve("01000000003");
        doThrow(new IllegalStateException("boom")).when(ruleService).sendDelayAlert(eq(broken));

        at(10, 15);
        scheduler.runOnce();

        assertThat(outboxTypes(first)).contains(NotificationType.CUSTOMER_DELAYED);
        assertThat(outboxTypes(last)).contains(NotificationType.CUSTOMER_DELAYED);
        assertThat(outboxTypes(broken)).doesNotContain(NotificationType.CUSTOMER_DELAYED);
        assertThat(reservationRepository.findById(broken).orElseThrow().getDelayAlertSentAt()).isNull();
    }
}
