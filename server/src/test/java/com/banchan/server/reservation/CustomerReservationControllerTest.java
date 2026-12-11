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
import com.banchan.server.store.Store;
import com.banchan.server.store.StoreRepository;
import com.banchan.server.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class CustomerReservationControllerTest extends IntegrationTestSupport {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10); // 목요일
    private static final LocalDateTime NOW = TODAY.atTime(10, 5);

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired StoreRepository storeRepository;
    @Autowired MenuItemRepository menuItemRepository;
    @Autowired DailyMenuRepository dailyMenuRepository;
    @Autowired ReservationRepository reservationRepository;
    @Autowired NotificationOutboxRepository outboxRepository;
    @Autowired TransactionTemplate tx;

    private record Fixture(Store store, DailyMenuItem japchae, DailyMenuItem anchovy, DailyMenuItem soldOut) {
        String slug() {
            return store.getSlug();
        }
    }

    @BeforeEach
    void setNow() {
        clock.setNow(NOW);
    }

    private Store newStore() {
        return storeRepository.save(Store.create("반찬가게", "cust-" + UUID.randomUUID().toString().substring(0, 8),
                "02-000-0000", LocalTime.of(9, 0), LocalTime.of(19, 30),
                EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)));
    }

    private MenuItem menuItem(Store store, String name, long price, MenuCategory category, int order) {
        return menuItemRepository.save(MenuItem.create(store, name, price, category, order));
    }

    private Fixture fixture(boolean publish) {
        Store store = newStore();
        MenuItem anchovy = menuItem(store, "멸치볶음", 3_500L, MenuCategory.STIR_FRIED, 2);
        MenuItem japchae = menuItem(store, "잡채", 5_000L, MenuCategory.MAIN, 1);
        MenuItem gimchi = menuItem(store, "김치찌개", 6_000L, MenuCategory.SOUP, 1);
        DailyMenu menu = DailyMenu.create(store, TODAY, List.of(anchovy, japchae, gimchi));
        if (publish) {
            menu.publish();
        }
        menu.getItems().get(2).markSoldOut();
        dailyMenuRepository.save(menu);
        List<DailyMenuItem> items = menu.getItems();
        return new Fixture(store, items.get(1), items.get(0), items.get(2));
    }

    private Map<String, Object> body(Fixture f, String phone, String pickupTime, Object... idAndQuantity) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i < idAndQuantity.length; i += 2) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("dailyMenuItemId", idAndQuantity[i]);
            line.put("quantity", idAndQuantity[i + 1]);
            items.add(line);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customerName", "김손님");
        body.put("phone", phone);
        body.put("pickupTime", pickupTime);
        body.put("items", items);
        body.put("privacyConsent", true);
        return body;
    }

    private Map<String, Object> simpleBody(Fixture f, String phone) {
        return body(f, phone, "11:00", f.japchae().getId(), 2, f.anchovy().getId(), 1);
    }

    private ResultActions reserve(Fixture f, Object body) throws Exception {
        return mvc.perform(post("/api/stores/" + f.slug() + "/reservations")
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }

    private String reserveOk(Fixture f, String phone) throws Exception {
        String json = reserve(f, simpleBody(f, phone)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).at("/data/reservationToken").asText();
    }

    private List<NotificationType> outboxTypes(long storeId) {
        return outboxRepository.findAll().stream()
                .filter(o -> o.getStoreId() == storeId)
                .map(NotificationOutbox::getType).toList();
    }

    @Test
    void todayShowsPublishedMenuAndSlots() throws Exception {
        Fixture f = fixture(true);

        String json = mvc.perform(get("/api/stores/" + f.slug() + "/today"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.store.name").value("반찬가게"))
                .andExpect(jsonPath("$.data.store.phone").value("02-000-0000"))
                .andExpect(jsonPath("$.data.store.openTime").value("09:00"))
                .andExpect(jsonPath("$.data.store.closeTime").value("19:30"))
                .andExpect(jsonPath("$.data.openToday").value(true))
                .andExpect(jsonPath("$.data.menuPublished").value(true))
                .andExpect(jsonPath("$.data.pickupSlots[0]").value("11:00"))
                .andReturn().getResponse().getContentAsString();

        JsonNode data = objectMapper.readTree(json).get("data");
        // 분류 순서: 요리 → 국·찌개 순이 아니라 enum 순서(SOUP, MAIN, STIR_FRIED)
        assertThat(data.at("/categories/0/category").asText()).isEqualTo("SOUP");
        assertThat(data.at("/categories/0/label").asText()).isEqualTo("국·찌개");
        assertThat(data.at("/categories/0/items/0/name").asText()).isEqualTo("김치찌개");
        assertThat(data.at("/categories/0/items/0/soldOut").asBoolean()).isTrue();
        assertThat(data.at("/categories/1/category").asText()).isEqualTo("MAIN");
        assertThat(data.at("/categories/1/items/0/dailyMenuItemId").asLong()).isEqualTo(f.japchae().getId());
        assertThat(data.at("/categories/1/items/0/price").asLong()).isEqualTo(5_000L);
        assertThat(data.at("/categories/1/items/0/soldOut").asBoolean()).isFalse();
        assertThat(data.at("/categories/2/category").asText()).isEqualTo("STIR_FRIED");
    }

    @Test
    void todayBeforePublishIsEmpty() throws Exception {
        Fixture f = fixture(false);

        mvc.perform(get("/api/stores/" + f.slug() + "/today"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.openToday").value(true))
                .andExpect(jsonPath("$.data.menuPublished").value(false))
                .andExpect(jsonPath("$.data.categories").isEmpty())
                .andExpect(jsonPath("$.data.pickupSlots").isEmpty());
    }

    @Test
    void todayOnWeekendIsClosed() throws Exception {
        Fixture f = fixture(true);
        clock.setNow(LocalDate.of(2026, 12, 12).atTime(10, 5));

        mvc.perform(get("/api/stores/" + f.slug() + "/today"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.openToday").value(false))
                .andExpect(jsonPath("$.data.menuPublished").value(false))
                .andExpect(jsonPath("$.data.categories").isEmpty())
                .andExpect(jsonPath("$.data.pickupSlots").isEmpty());
    }

    @Test
    void unknownStoreIsNotFound() throws Exception {
        mvc.perform(get("/api/stores/no-such-store/today"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("STORE_NOT_FOUND"));
    }

    @Test
    void createReservationEnqueuesTwoNotifications() throws Exception {
        Fixture f = fixture(true);

        reserve(f, simpleBody(f, "010-1234-5678"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("REQUESTED"))
                .andExpect(jsonPath("$.data.pickupAt").value("2026-12-10T11:00:00"))
                .andExpect(jsonPath("$.data.reservationToken").isNotEmpty());

        assertThat(outboxTypes(f.store().getId()))
                .containsExactlyInAnyOrder(NotificationType.CUSTOMER_RECEIVED, NotificationType.OWNER_NEW_RESERVATION);
    }

    @Test
    void createdReservationStoresSnapshotsAndTokenHashOnly() throws Exception {
        Fixture f = fixture(true);

        String token = reserveOk(f, "010-1234-5678");

        Reservation saved = reservationRepository.findAll().stream()
                .filter(r -> r.getAccessTokenHash().equals(AccessTokens.hash(token))).findFirst().orElseThrow();
        assertThat(saved.getPhone()).isEqualTo("01012345678");
        assertThat(saved.getExpiresAt()).isEqualTo(NOW.plusMinutes(30));
        assertThat(saved.getDelayAlertAt()).isEqualTo(NOW.plusMinutes(10));
        assertThat(saved.getAccessTokenHash()).isNotEqualTo(token);
    }

    @Test
    void rejectsItemNotInTodaysPublishedMenu() throws Exception {
        Fixture f = fixture(true);
        Fixture other = fixture(true);
        // 어제 메뉴 항목
        MenuItem old = menuItem(f.store(), "어제반찬", 1_000L, MenuCategory.DRIED, 9);
        DailyMenu yesterday = DailyMenu.create(f.store(), TODAY.minusDays(1), List.of(old));
        yesterday.publish();
        dailyMenuRepository.save(yesterday);
        Long yesterdayItemId = yesterday.getItems().get(0).getId();

        reserve(f, body(f, "01012345678", "11:00", yesterdayItemId, 1))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ITEM_NOT_AVAILABLE"));
        // 다른 가게 항목
        reserve(f, body(f, "01012345678", "11:00", other.japchae().getId(), 1))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ITEM_NOT_AVAILABLE"));
        // 존재하지 않는 항목
        reserve(f, body(f, "01012345678", "11:00", 999_999_999L, 1))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ITEM_NOT_AVAILABLE"));
        // 공개 전
        Fixture unpublished = fixture(false);
        reserve(unpublished, simpleBody(unpublished, "01012345678"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DAILY_MENU_NOT_PUBLISHED"));
    }

    @Test
    void rejectsSoldOutItem() throws Exception {
        Fixture f = fixture(true);

        reserve(f, body(f, "01012345678", "11:00", f.soldOut().getId(), 1))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ITEM_NOT_AVAILABLE"));
    }

    @Test
    void rejectsClosedDayAndBadPickupTime() throws Exception {
        Fixture f = fixture(true);

        reserve(f, body(f, "01012345678", "10:00", f.japchae().getId(), 1))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PICKUP_TIME"));
        reserve(f, body(f, "01012345678", "11:10", f.japchae().getId(), 1))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PICKUP_TIME"));

        clock.setNow(LocalDate.of(2026, 12, 12).atTime(10, 5));
        reserve(f, body(f, "01012345678", "11:00", f.japchae().getId(), 1))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STORE_CLOSED_TODAY"));
    }

    @Test
    void activeLimitCountsNormalizedPhone() throws Exception {
        Fixture f = fixture(true);
        reserveOk(f, "010-1234-5678");
        reserveOk(f, "010-1234-5678");

        reserve(f, simpleBody(f, "01012345678"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOO_MANY_ACTIVE_RESERVATIONS"));
    }

    @Test
    void concurrentRequestsFromSamePhoneCannotExceedActiveLimit() throws Exception {
        Fixture f = fixture(true);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<Integer>> calls = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                calls.add(() -> reserve(f, simpleBody(f, "010-9999-0000"))
                        .andReturn().getResponse().getStatus());
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : pool.invokeAll(calls)) {
                statuses.add(future.get());
            }
            assertThat(statuses).containsExactlyInAnyOrder(201, 201, 409, 409);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void requiresPrivacyConsent() throws Exception {
        Fixture f = fixture(true);
        Map<String, Object> body = simpleBody(f, "01012345678");
        body.put("privacyConsent", false);

        reserve(f, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRIVACY_CONSENT_REQUIRED"));

        body.remove("privacyConsent");
        reserve(f, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PRIVACY_CONSENT_REQUIRED"));
    }

    @Test
    void fullWidthSpaceOnlyNameIsBadRequest() throws Exception {
        Fixture f = fixture(true);
        Map<String, Object> body = simpleBody(f, "01012345678");
        body.put("customerName", "\u3000");
        reserve(f, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    void twentyCharNameWithSurroundingSpacesIsAccepted() throws Exception {
        Fixture f = fixture(true);
        Map<String, Object> body = simpleBody(f, "01012345678");
        body.put("customerName", "  " + "가".repeat(20) + "\u3000 ");
        reserve(f, body).andExpect(status().isCreated());
    }

    @Test
    void invalidRequestShapesAreBadRequest() throws Exception {
        Fixture f = fixture(true);
        Long id = f.japchae().getId();

        reserve(f, simpleBody(f, "123")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PHONE"));
        reserve(f, body(f, "01012345678", "11:00", id, 0)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        reserve(f, body(f, "01012345678", "11:00", id, 21)).andExpect(status().isBadRequest());
        reserve(f, body(f, "01012345678", "11:00", id, 1, id, 2)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        reserve(f, body(f, "01012345678", "11:00")).andExpect(status().isBadRequest());
        reserve(f, body(f, "01012345678", "25:99", id, 1)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        Map<String, Object> blankName = simpleBody(f, "01012345678");
        blankName.put("customerName", " ");
        reserve(f, blankName).andExpect(status().isBadRequest());
        Map<String, Object> longName = simpleBody(f, "01012345678");
        longName.put("customerName", "가".repeat(21));
        reserve(f, longName).andExpect(status().isBadRequest());
    }

    @Test
    void customerViewMasksPhone() throws Exception {
        Fixture f = fixture(true);
        String token = reserveOk(f, "010-1234-5678");

        String json = mvc.perform(get("/api/reservations/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.phoneMasked").value("010-****-5678"))
                .andExpect(jsonPath("$.data.storeName").value("반찬가게"))
                .andExpect(jsonPath("$.data.storePhone").value("02-000-0000"))
                .andExpect(jsonPath("$.data.status").value("REQUESTED"))
                .andExpect(jsonPath("$.data.pickupAt").value("2026-12-10T11:00:00"))
                .andExpect(jsonPath("$.data.totalPrice").value(13_500))
                .andExpect(jsonPath("$.data.cancellable").value(true))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].name").value("잡채"))
                .andExpect(jsonPath("$.data.items[0].requestedQuantity").value(2))
                .andExpect(jsonPath("$.data.items[0].unitPrice").value(5_000))
                .andReturn().getResponse().getContentAsString();

        assertThat(json).doesNotContain("01012345678");
    }

    @Test
    void unknownTokenIsNotFound() throws Exception {
        mvc.perform(get("/api/reservations/not-a-token"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND"));
        mvc.perform(post("/api/reservations/not-a-token/cancel"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND"));
    }

    @Test
    void cancelRequestedReservationDoesNotNotifyOwner() throws Exception {
        Fixture f = fixture(true);
        String token = reserveOk(f, "010-1234-5678");

        mvc.perform(post("/api/reservations/" + token + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.cancellable").value(false));

        assertThat(outboxTypes(f.store().getId())).doesNotContain(NotificationType.OWNER_CONFIRMED_CANCELLED);
    }

    @Test
    void cancelConfirmedReservationNotifiesOwner() throws Exception {
        Fixture f = fixture(true);
        String token = reserveOk(f, "010-1234-5678");
        confirm(token);

        mvc.perform(post("/api/reservations/" + token + "/cancel")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        assertThat(outboxTypes(f.store().getId())).contains(NotificationType.OWNER_CONFIRMED_CANCELLED);
    }

    @Test
    void cancelAtOrAfterPickupTimeIsRejectedAndNotCancellable() throws Exception {
        Fixture f = fixture(true);
        String token = reserveOk(f, "010-1234-5678");
        clock.setNow(TODAY.atTime(11, 0));

        mvc.perform(get("/api/reservations/" + token)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cancellable").value(false));
        mvc.perform(post("/api/reservations/" + token + "/cancel"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CANCEL_TOO_LATE"));
    }

    @Test
    void cancelTwiceIsInvalidTransition() throws Exception {
        Fixture f = fixture(true);
        String token = reserveOk(f, "010-1234-5678");
        mvc.perform(post("/api/reservations/" + token + "/cancel")).andExpect(status().isOk());

        mvc.perform(post("/api/reservations/" + token + "/cancel"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
    }

    private void confirm(String token) {
        tx.executeWithoutResult(status -> {
            Reservation reservation = reservationRepository
                    .findWithItemsByAccessTokenHash(AccessTokens.hash(token)).orElseThrow();
            Map<Long, Integer> all = new LinkedHashMap<>();
            reservation.getItems().forEach(item -> all.put(item.getId(), item.getRequestedQuantity()));
            reservation.confirm(all, NOW);
        });
    }
}
