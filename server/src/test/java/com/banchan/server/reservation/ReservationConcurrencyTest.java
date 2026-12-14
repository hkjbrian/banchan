package com.banchan.server.reservation;

import com.banchan.server.common.BusinessException;
import com.banchan.server.menu.DailyMenu;
import com.banchan.server.menu.DailyMenuItem;
import com.banchan.server.menu.DailyMenuRepository;
import com.banchan.server.menu.MenuCategory;
import com.banchan.server.menu.MenuItem;
import com.banchan.server.menu.MenuItemRepository;
import com.banchan.server.reservation.dto.ConfirmReservationRequest;
import com.banchan.server.reservation.dto.CreateReservationRequest;
import com.banchan.server.store.Store;
import com.banchan.server.store.StoreRepository;
import com.banchan.server.support.IntegrationTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 사장님 처리와 손님 취소가 같은 예약에 동시에 들어올 때, 둘 다 "접수됨"을 보고 각자 바꾸는 일(갱신 유실)이
 * 없는지 본다. 스레드가 커밋된 데이터를 봐야 하므로 테스트 트랜잭션 없이 돌리고, 만든 행은 직접 지운다.
 */
class ReservationConcurrencyTest extends IntegrationTestSupport {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10); // 목요일
    private static final int ROUNDS = 10;

    @Autowired StoreRepository storeRepository;
    @Autowired MenuItemRepository menuItemRepository;
    @Autowired DailyMenuRepository dailyMenuRepository;
    @Autowired ReservationRepository reservationRepository;
    @Autowired CustomerReservationService customerReservationService;
    @Autowired OwnerReservationService ownerReservationService;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;

    private Store store;
    private DailyMenuItem japchae;

    private record Outcome(boolean ownerSucceeded, boolean customerSucceeded) {
    }

    private record Snapshot(ReservationStatus status, List<ReservationStatus> fromStatuses,
                            List<ReservationStatus> toStatuses) {
    }

    @BeforeEach
    void setUp() {
        clock.setNow(TODAY.atTime(10, 5));
        store = storeRepository.save(Store.create("반찬가게", "conc-" + UUID.randomUUID().toString().substring(0, 8),
                "02-000-0000", LocalTime.of(9, 0), LocalTime.of(19, 30),
                EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)));
        MenuItem menuItem = menuItemRepository.save(MenuItem.create(store, "잡채", 5_000L, MenuCategory.MAIN, 1));
        DailyMenu menu = DailyMenu.create(store, TODAY, List.of(menuItem));
        menu.publish();
        dailyMenuRepository.save(menu);
        japchae = menu.getItems().get(0);
    }

    @AfterEach
    void cleanUp() {
        Long storeId = store.getId();
        jdbc.update("DELETE FROM notification_outbox WHERE store_id = ?", storeId);
        jdbc.update("DELETE h FROM reservation_status_history h JOIN reservation r ON r.id = h.reservation_id"
                + " WHERE r.store_id = ?", storeId);
        jdbc.update("DELETE i FROM reservation_item i JOIN reservation r ON r.id = i.reservation_id"
                + " WHERE r.store_id = ?", storeId);
        jdbc.update("DELETE FROM reservation WHERE store_id = ?", storeId);
        jdbc.update("DELETE i FROM daily_menu_item i JOIN daily_menu m ON m.id = i.daily_menu_id"
                + " WHERE m.store_id = ?", storeId);
        jdbc.update("DELETE FROM daily_menu WHERE store_id = ?", storeId);
        jdbc.update("DELETE FROM menu_item WHERE store_id = ?", storeId);
        jdbc.update("DELETE FROM store WHERE id = ?", storeId);
    }

    /**
     * 확인과 취소: 취소가 먼저면 확인은 409, 확인이 먼저면 확인된 예약을 취소하는 것이라 둘 다 성공한다(7-1).
     * 어느 쪽이든 "접수됨"에서 나간 상태 변경은 정확히 하나이고, 이력은 끊김 없이 이어져야 한다.
     */
    @Test
    void ownerConfirmAndCustomerCancelNeverBothLeaveRequested() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            String token = reserve(round);
            Long id = idOf(token);
            Long itemId = tx.execute(s -> reservationRepository.findById(id).orElseThrow().getItems().get(0).getId());
            ConfirmReservationRequest confirmAll = new ConfirmReservationRequest(
                    List.of(new ConfirmReservationRequest.Line(itemId, 1)), null);

            Outcome outcome = race(
                    () -> ownerReservationService.confirm(store.getId(), id, confirmAll),
                    () -> customerReservationService.cancel(token));
            Snapshot snapshot = snapshot(id);

            assertThat(outcome.customerSucceeded()).as("round %d: 취소는 어느 순서든 성공", round).isTrue();
            assertThat(snapshot.status()).as("round %d", round).isEqualTo(ReservationStatus.CANCELLED);
            assertThat(snapshot.fromStatuses()).as("round %d: 접수됨에서 나간 변경은 하나", round)
                    .filteredOn(s -> s == ReservationStatus.REQUESTED).hasSize(1);
            assertChained(snapshot, round);
            if (outcome.ownerSucceeded()) {
                assertThat(snapshot.toStatuses()).containsExactly(ReservationStatus.REQUESTED,
                        ReservationStatus.CONFIRMED, ReservationStatus.CANCELLED);
            } else {
                assertThat(snapshot.toStatuses()).containsExactly(ReservationStatus.REQUESTED,
                        ReservationStatus.CANCELLED);
            }
        }
    }

    /** 거절과 취소: 둘 다 "접수됨"에서만 가능하므로 매번 정확히 하나만 성공하고 이력은 2행이다. */
    @Test
    void ownerRejectAndCustomerCancelExactlyOneSucceeds() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            String token = reserve(round);
            Long id = idOf(token);

            Outcome outcome = race(
                    () -> ownerReservationService.reject(store.getId(), id, RejectReason.SOLD_OUT),
                    () -> customerReservationService.cancel(token));
            Snapshot snapshot = snapshot(id);

            assertThat(outcome.ownerSucceeded() ^ outcome.customerSucceeded())
                    .as("round %d: 정확히 하나만 성공 (%s)", round, outcome).isTrue();
            assertThat(snapshot.status()).isEqualTo(
                    outcome.ownerSucceeded() ? ReservationStatus.REJECTED : ReservationStatus.CANCELLED);
            assertThat(snapshot.toStatuses()).hasSize(2);
            assertChained(snapshot, round);
        }
    }

    private String reserve(int round) {
        String phone = String.format("010%08d", 70_000_000 + round);
        return customerReservationService.create(store.getSlug(), new CreateReservationRequest("김손님", phone, "11:00",
                List.of(new CreateReservationRequest.Line(japchae.getId(), 1)), true)).reservationToken();
    }

    private Long idOf(String token) {
        return reservationRepository.findWithItemsByAccessTokenHash(AccessTokens.hash(token)).orElseThrow().getId();
    }

    /** 두 작업을 동시에 출발시키고, 각자 성공했는지(업무 예외 없이 끝났는지) 돌려준다. */
    private Outcome race(Runnable owner, Runnable customer) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> ownerResult = pool.submit(attempt(owner, ready, start));
            Future<Boolean> customerResult = pool.submit(attempt(customer, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            return new Outcome(ownerResult.get(10, TimeUnit.SECONDS), customerResult.get(10, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    private static Callable<Boolean> attempt(Runnable action, CountDownLatch ready, CountDownLatch start) {
        return () -> {
            ready.countDown();
            start.await();
            try {
                action.run();
                return true;
            } catch (BusinessException e) {
                assertThat(e.getErrorCode()).isEqualTo(ReservationErrorCode.INVALID_STATUS_TRANSITION);
                return false;
            }
        };
    }

    private Snapshot snapshot(Long id) {
        return tx.execute(s -> {
            Reservation reservation = reservationRepository.findById(id).orElseThrow();
            return new Snapshot(reservation.getStatus(),
                    reservation.getHistories().stream().map(ReservationStatusHistory::getFromStatus).toList(),
                    reservation.getHistories().stream().map(ReservationStatusHistory::getToStatus).toList());
        });
    }

    /** 각 이력의 이전 상태가 바로 앞 이력의 다음 상태와 같아야 한다(같은 상태에서 두 번 나가지 않음). */
    private static void assertChained(Snapshot snapshot, int round) {
        assertThat(snapshot.fromStatuses().get(0)).isNull();
        for (int i = 1; i < snapshot.toStatuses().size(); i++) {
            assertThat(snapshot.fromStatuses().get(i)).as("round %d history %d", round, i)
                    .isEqualTo(snapshot.toStatuses().get(i - 1));
        }
        assertThat(snapshot.toStatuses().getLast()).isEqualTo(snapshot.status());
    }
}
