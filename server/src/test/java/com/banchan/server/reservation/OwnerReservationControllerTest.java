package com.banchan.server.reservation;

import com.banchan.server.auth.JwtProvider;
import com.banchan.server.auth.Role;
import com.banchan.server.menu.DailyMenu;
import com.banchan.server.menu.DailyMenuItem;
import com.banchan.server.menu.DailyMenuItemRepository;
import com.banchan.server.menu.DailyMenuRepository;
import com.banchan.server.menu.MenuCategory;
import com.banchan.server.menu.MenuItem;
import com.banchan.server.menu.MenuItemRepository;
import com.banchan.server.notification.NotificationOutbox;
import com.banchan.server.notification.NotificationOutboxRepository;
import com.banchan.server.notification.NotificationType;
import com.banchan.server.reservation.dto.CreateReservationRequest;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class OwnerReservationControllerTest extends IntegrationTestSupport {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10); // 목요일
    private static final LocalDateTime NOW = TODAY.atTime(10, 5);

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JwtProvider jwtProvider;
    @Autowired StoreRepository storeRepository;
    @Autowired MenuItemRepository menuItemRepository;
    @Autowired DailyMenuRepository dailyMenuRepository;
    @Autowired DailyMenuItemRepository dailyMenuItemRepository;
    @Autowired ReservationRepository reservationRepository;
    @Autowired NotificationOutboxRepository outboxRepository;
    @Autowired CustomerReservationService customerReservationService;
    @Autowired TransactionTemplate tx;

    private record Fixture(Store store, MenuItem japchaeMenu, MenuItem anchovyMenu,
                           DailyMenuItem japchae, DailyMenuItem anchovy) {
    }

    @BeforeEach
    void setNow() {
        clock.setNow(NOW);
    }

    private Fixture fixture() {
        Store store = storeRepository.save(Store.create("반찬가게", "own-" + UUID.randomUUID().toString().substring(0, 8),
                "02-000-0000", LocalTime.of(9, 0), LocalTime.of(19, 30),
                EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                        DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)));
        MenuItem japchae = menuItemRepository.save(MenuItem.create(store, "잡채", 5_000L, MenuCategory.MAIN, 1));
        MenuItem anchovy = menuItemRepository.save(MenuItem.create(store, "멸치볶음", 3_500L, MenuCategory.STIR_FRIED, 1));
        DailyMenu menu = DailyMenu.create(store, TODAY, List.of(japchae, anchovy));
        menu.publish();
        dailyMenuRepository.save(menu);
        return new Fixture(store, japchae, anchovy, menu.getItems().get(0), menu.getItems().get(1));
    }

    /** 손님 경로로 예약을 넣고 예약 ID를 돌려준다. 기본: 잡채 2, 멸치볶음 1. */
    private Long reserve(Fixture f, String phone, String pickupTime) {
        return reserve(f, phone, pickupTime, f.japchae().getId(), 2, f.anchovy().getId(), 1);
    }

    private Long reserve(Fixture f, String phone, String pickupTime, Object... idAndQuantity) {
        List<CreateReservationRequest.Line> lines = new ArrayList<>();
        for (int i = 0; i < idAndQuantity.length; i += 2) {
            lines.add(new CreateReservationRequest.Line((Long) idAndQuantity[i], (Integer) idAndQuantity[i + 1]));
        }
        String token = customerReservationService.create(f.store().getSlug(),
                new CreateReservationRequest("김손님", phone, pickupTime, lines, true)).reservationToken();
        return reservationRepository.findWithItemsByAccessTokenHash(AccessTokens.hash(token)).orElseThrow().getId();
    }

    private String ownerToken(Store store) {
        return "Bearer " + jwtProvider.generateAccessToken(1L, Role.OWNER, store.getId());
    }

    private ResultActions send(MockHttpServletRequestBuilder request, Store store, Object body) throws Exception {
        request.header("Authorization", ownerToken(store));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private JsonNode data(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("data");
    }

    /** 요청 그대로(전부) 확인하는 본문. */
    private Map<String, Object> confirmAllBody(Long reservationId) {
        return tx.execute(status -> {
            Reservation reservation = reservationRepository.findById(reservationId).orElseThrow();
            List<Map<String, Object>> items = new ArrayList<>();
            reservation.getItems().forEach(item -> items.add(line(item.getId(), item.getRequestedQuantity())));
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("items", items);
            return body;
        });
    }

    private List<Long> reservationItemIds(Long reservationId) {
        return tx.execute(status -> reservationRepository.findById(reservationId).orElseThrow()
                .getItems().stream().map(ReservationItem::getId).toList());
    }

    private static Map<String, Object> line(Object reservationItemId, Object confirmedQuantity) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("reservationItemId", reservationItemId);
        line.put("confirmedQuantity", confirmedQuantity);
        return line;
    }

    private ResultActions confirm(Fixture f, Long id, Object body) throws Exception {
        return send(post("/api/owner/reservations/" + id + "/confirm"), f.store(), body);
    }

    private ReservationStatus statusOf(Long id) {
        return reservationRepository.findById(id).orElseThrow().getStatus();
    }

    private List<NotificationType> outboxTypes(Long reservationId) {
        return outboxRepository.findAll().stream()
                .filter(o -> o.getReservationId().equals(reservationId))
                .map(NotificationOutbox::getType).toList();
    }

    @Test
    void listOrdersRequestedFirst() throws Exception {
        Fixture f = fixture();
        Long rejected = reserve(f, "01000000001", "11:00");
        Long confirmedLate = reserve(f, "01000000002", "12:00");
        clock.setNow(NOW.plusMinutes(1));
        Long requestedOld = reserve(f, "01000000003", "11:00");
        Long confirmedEarly = reserve(f, "01000000004", "11:30");
        Long cancelled = reserve(f, "01000000005", "11:00");
        clock.setNow(NOW.plusMinutes(2));
        Long requestedNew = reserve(f, "01000000006", "11:00");

        clock.setNow(NOW.plusMinutes(3));
        send(post("/api/owner/reservations/" + rejected + "/reject"), f.store(), Map.of("reason", "SOLD_OUT"))
                .andExpect(status().isOk());
        confirm(f, confirmedLate, confirmAllBody(confirmedLate)).andExpect(status().isOk());
        confirm(f, confirmedEarly, confirmAllBody(confirmedEarly)).andExpect(status().isOk());
        clock.setNow(NOW.plusMinutes(4));
        tx.executeWithoutResult(s -> reservationRepository.findById(cancelled).orElseThrow()
                .cancelByCustomer(NOW.plusMinutes(4)));

        JsonNode list = data(send(get("/api/owner/reservations"), f.store(), null).andExpect(status().isOk()));

        // 접수됨(접수 오래된 순) → 확인됨(픽업 이른 순) → 나머지(최근 변경 순)
        assertThat(list).extracting(n -> n.get("id").asLong())
                .containsExactly(requestedOld, requestedNew, confirmedEarly, confirmedLate, cancelled, rejected);
        assertThat(list).extracting(n -> n.get("status").asText())
                .containsExactly("REQUESTED", "REQUESTED", "CONFIRMED", "CONFIRMED", "CANCELLED", "REJECTED");
        JsonNode first = list.get(0);
        assertThat(first.get("customerName").asText()).isEqualTo("김손님");
        assertThat(first.get("pickupAt").asText()).isEqualTo("2026-12-10T11:00:00");
        assertThat(first.get("requestedAt").asText()).isEqualTo("2026-12-10T10:06:00");
        assertThat(first.get("itemCount").asInt()).isEqualTo(2);
        assertThat(first.get("totalPrice").asLong()).isEqualTo(13_500L);
    }

    @Test
    void listDefaultsToTodayAndAcceptsDate() throws Exception {
        Fixture f = fixture();
        Long id = reserve(f, "01012345678", "11:00");

        JsonNode today = data(send(get("/api/owner/reservations?date=2026-12-10"), f.store(), null)
                .andExpect(status().isOk()));
        assertThat(today).extracting(n -> n.get("id").asLong()).containsExactly(id);

        JsonNode yesterday = data(send(get("/api/owner/reservations?date=2026-12-09"), f.store(), null)
                .andExpect(status().isOk()));
        assertThat(yesterday).isEmpty();

        send(get("/api/owner/reservations?date=12/10"), f.store(), null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    void listFlagsSoldOutAndNoShowCount() throws Exception {
        Fixture f = fixture();
        Fixture other = fixture();
        // 같은 번호의 안 옴 1건(이 가게) + 다른 가게의 안 옴 1건(세지 않음)
        Long noShow = reserve(f, "010-1111-2222", "11:00");
        confirm(f, noShow, confirmAllBody(noShow)).andExpect(status().isOk());
        send(post("/api/owner/reservations/" + noShow + "/no-show"), f.store(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("NO_SHOW"));
        Long otherNoShow = reserve(other, "010-1111-2222", "11:00");
        confirm(other, otherNoShow, confirmAllBody(otherNoShow)).andExpect(status().isOk());
        send(post("/api/owner/reservations/" + otherNoShow + "/no-show"), other.store(), null)
                .andExpect(status().isOk());

        Long withSoldOut = reserve(f, "010-1111-2222", "11:30");
        Long confirmedWithSoldOut = reserve(f, "01033334444", "11:30");
        confirm(f, confirmedWithSoldOut, confirmAllBody(confirmedWithSoldOut)).andExpect(status().isOk());
        Long japchaeOnly = reserve(f, "01055556666", "11:30", f.japchae().getId(), 1);
        send(patch("/api/owner/daily-menu-items/" + f.anchovy().getId()), f.store(), Map.of("soldOut", true))
                .andExpect(status().isOk());

        JsonNode list = data(send(get("/api/owner/reservations"), f.store(), null).andExpect(status().isOk()));

        Map<Long, JsonNode> byId = new LinkedHashMap<>();
        list.forEach(n -> byId.put(n.get("id").asLong(), n));
        assertThat(byId.get(withSoldOut).get("containsSoldOutItem").asBoolean()).isTrue();
        assertThat(byId.get(withSoldOut).get("noShowCount").asLong()).isEqualTo(1L);
        assertThat(byId.get(noShow).get("noShowCount").asLong()).isEqualTo(1L);
        // 품절 표시는 접수됨에만
        assertThat(byId.get(confirmedWithSoldOut).get("containsSoldOutItem").asBoolean()).isFalse();
        assertThat(byId.get(confirmedWithSoldOut).get("noShowCount").asLong()).isZero();
        assertThat(byId.get(japchaeOnly).get("containsSoldOutItem").asBoolean()).isFalse();

        send(get("/api/owner/reservations/" + withSoldOut), f.store(), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.containsSoldOutItem").value(true))
                .andExpect(jsonPath("$.data.noShowCount").value(1))
                .andExpect(jsonPath("$.data.items[0].soldOutNow").value(false))
                .andExpect(jsonPath("$.data.items[1].soldOutNow").value(true));
    }

    @Test
    void detailShowsItems() throws Exception {
        Fixture f = fixture();
        Long id = reserve(f, "01012345678", "11:00");
        List<Long> itemIds = reservationItemIds(id);

        send(get("/api/owner/reservations/" + id), f.store(), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id))
                .andExpect(jsonPath("$.data.status").value("REQUESTED"))
                .andExpect(jsonPath("$.data.itemCount").value(2))
                .andExpect(jsonPath("$.data.totalPrice").value(13_500))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].reservationItemId").value(itemIds.get(0)))
                .andExpect(jsonPath("$.data.items[0].dailyMenuItemId").value(f.japchae().getId()))
                .andExpect(jsonPath("$.data.items[0].name").value("잡채"))
                .andExpect(jsonPath("$.data.items[0].unitPrice").value(5_000))
                .andExpect(jsonPath("$.data.items[0].requestedQuantity").value(2))
                .andExpect(jsonPath("$.data.items[0].confirmedQuantity").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].soldOutNow").value(false))
                .andExpect(jsonPath("$.data.items[1].name").value("멸치볶음"));
    }

    @Test
    void ownerSeesFullPhone() throws Exception {
        Fixture f = fixture();
        Long id = reserve(f, "010-1234-5678", "11:00");

        send(get("/api/owner/reservations/" + id), f.store(), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.phone").value("01012345678"));
        send(get("/api/owner/reservations"), f.store(), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].phone").value("01012345678"));
    }

    @Test
    void confirmAllEnqueuesConfirmedMessage() throws Exception {
        Fixture f = fixture();
        Long id = reserve(f, "01012345678", "11:00");

        confirm(f, id, confirmAllBody(id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.items[0].confirmedQuantity").value(2));

        assertThat(outboxTypes(id)).contains(NotificationType.CUSTOMER_CONFIRMED)
                .doesNotContain(NotificationType.CUSTOMER_PARTIALLY_CONFIRMED);
    }

    @Test
    void confirmPartialEnqueuesPartialMessageAndMarksSoldOut() throws Exception {
        Fixture f = fixture();
        Long id = reserve(f, "01012345678", "11:00");
        List<Long> itemIds = reservationItemIds(id);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", List.of(line(itemIds.get(0), 2), line(itemIds.get(1), 0)));
        body.put("markSoldOutDailyMenuItemIds", List.of(f.anchovy().getId()));

        confirm(f, id, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.totalPrice").value(10_000))
                .andExpect(jsonPath("$.data.items[1].confirmedQuantity").value(0))
                .andExpect(jsonPath("$.data.items[1].soldOutNow").value(true));

        assertThat(dailyMenuItemRepository.findById(f.anchovy().getId()).orElseThrow().isSoldOut()).isTrue();
        assertThat(dailyMenuItemRepository.findById(f.japchae().getId()).orElseThrow().isSoldOut()).isFalse();
        assertThat(outboxTypes(id)).contains(NotificationType.CUSTOMER_PARTIALLY_CONFIRMED)
                .doesNotContain(NotificationType.CUSTOMER_CONFIRMED);
    }

    @Test
    void confirmWithSoldOutItemOutsideTodaysMenuRollsBack() throws Exception {
        Fixture f = fixture();
        Fixture other = fixture();
        Long id = reserve(f, "01012345678", "11:00");
        MenuItem old = menuItemRepository.save(MenuItem.create(f.store(), "어제반찬", 1_000L, MenuCategory.DRIED, 9));
        DailyMenu yesterday = DailyMenu.create(f.store(), TODAY.minusDays(1), List.of(old));
        dailyMenuRepository.save(yesterday);
        Long yesterdayItemId = yesterday.getItems().get(0).getId();

        for (Long foreignId : List.of(other.anchovy().getId(), yesterdayItemId, 999_999_999L)) {
            Map<String, Object> body = confirmAllBody(id);
            body.put("markSoldOutDailyMenuItemIds", List.of(f.anchovy().getId(), foreignId));

            confirm(f, id, body)
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ITEM_NOT_AVAILABLE"));
        }

        assertThat(statusOf(id)).isEqualTo(ReservationStatus.REQUESTED);
        assertThat(dailyMenuItemRepository.findById(f.anchovy().getId()).orElseThrow().isSoldOut()).isFalse();
        assertThat(dailyMenuItemRepository.findById(other.anchovy().getId()).orElseThrow().isSoldOut()).isFalse();
        assertThat(outboxTypes(id)).doesNotContain(
                NotificationType.CUSTOMER_CONFIRMED, NotificationType.CUSTOMER_PARTIALLY_CONFIRMED);
    }

    @Test
    void confirmTwiceReturnsConflictAndEnqueuesOnce() throws Exception {
        Fixture f = fixture();
        Long id = reserve(f, "01012345678", "11:00");

        confirm(f, id, confirmAllBody(id)).andExpect(status().isOk());
        confirm(f, id, confirmAllBody(id))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));

        assertThat(outboxTypes(id)).filteredOn(t -> t == NotificationType.CUSTOMER_CONFIRMED).hasSize(1);
    }

    @Test
    void confirmOrRejectAfterExpiryIsConflictAndChangesNothing() throws Exception {
        Fixture f = fixture();
        Long id = reserve(f, "01012345678", "11:00"); // 10:05 접수 → 10:35 만료
        clock.setNow(TODAY.atTime(10, 35));

        confirm(f, id, confirmAllBody(id))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
        send(post("/api/owner/reservations/" + id + "/reject"), f.store(), Map.of("reason", "SOLD_OUT"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));

        assertThat(statusOf(id)).isEqualTo(ReservationStatus.REQUESTED);
        assertThat(outboxTypes(id)).containsExactlyInAnyOrder(
                NotificationType.CUSTOMER_RECEIVED, NotificationType.OWNER_NEW_RESERVATION);
    }

    @Test
    void confirmJustBeforeExpiryWorks() throws Exception {
        Fixture f = fixture();
        Long id = reserve(f, "01012345678", "11:00");
        clock.setNow(TODAY.atTime(10, 34, 59));

        confirm(f, id, confirmAllBody(id)).andExpect(status().isOk());
    }

    @Test
    void rejectEnqueuesRejectedMessage() throws Exception {
        Fixture f = fixture();
        Long id = reserve(f, "01012345678", "11:00");

        send(post("/api/owner/reservations/" + id + "/reject"), f.store(), Map.of("reason", "TIME_UNAVAILABLE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));

        assertThat(outboxTypes(id)).contains(NotificationType.CUSTOMER_REJECTED);
        assertThat(reservationRepository.findById(id).orElseThrow().getRejectReason())
                .isEqualTo(RejectReason.TIME_UNAVAILABLE);
    }

    @Test
    void pickupAndNoShowRequireConfirmed() throws Exception {
        Fixture f = fixture();
        Long id = reserve(f, "01012345678", "11:00");

        send(post("/api/owner/reservations/" + id + "/pickup"), f.store(), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
        send(post("/api/owner/reservations/" + id + "/no-show"), f.store(), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));

        confirm(f, id, confirmAllBody(id)).andExpect(status().isOk());
        send(post("/api/owner/reservations/" + id + "/pickup"), f.store(), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PICKED_UP"));
        send(post("/api/owner/reservations/" + id + "/no-show"), f.store(), null)
                .andExpect(status().isConflict());
    }

    @Test
    void invalidRequestBodiesAreBadRequest() throws Exception {
        Fixture f = fixture();
        Long id = reserve(f, "01012345678", "11:00");
        List<Long> itemIds = reservationItemIds(id);

        confirm(f, id, Map.of("items", List.of()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        confirm(f, id, Map.of())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        confirm(f, id, Map.of("items", List.of(line(null, 1), line(itemIds.get(1), 1))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        confirm(f, id, Map.of("items", List.of(line(itemIds.get(0), null), line(itemIds.get(1), 1))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        confirm(f, id, Map.of("items", List.of(line(itemIds.get(0), 21), line(itemIds.get(1), 1))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        confirm(f, id, Map.of("items", List.of(line(itemIds.get(0), -1), line(itemIds.get(1), 1))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        confirm(f, id, Map.of("items", List.of(line(itemIds.get(0), 1), line(itemIds.get(0), 1))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        // 형식은 맞지만 도메인 규칙 위반
        confirm(f, id, Map.of("items", List.of(line(itemIds.get(0), 3), line(itemIds.get(1), 1))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_CONFIRMED_QUANTITY"));
        confirm(f, id, Map.of("items", List.of(line(itemIds.get(0), 0), line(itemIds.get(1), 0))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ALL_ITEMS_REMOVED"));

        send(post("/api/owner/reservations/" + id + "/reject"), f.store(), Map.of())
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        send(post("/api/owner/reservations/" + id + "/reject"), f.store(), Map.of("reason", "NOPE"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));

        assertThat(statusOf(id)).isEqualTo(ReservationStatus.REQUESTED);
    }

    @Test
    void ownerCannotAccessOtherStoreReservation() throws Exception {
        Fixture mine = fixture();
        Fixture theirs = fixture();
        Long id = reserve(theirs, "01012345678", "11:00");

        send(get("/api/owner/reservations/" + id), mine.store(), null)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND"));
        confirm(mine, id, confirmAllBody(id))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESERVATION_NOT_FOUND"));
        send(post("/api/owner/reservations/" + id + "/reject"), mine.store(), Map.of("reason", "OTHER"))
                .andExpect(status().isNotFound());
        send(post("/api/owner/reservations/" + id + "/pickup"), mine.store(), null)
                .andExpect(status().isNotFound());
        send(post("/api/owner/reservations/" + id + "/no-show"), mine.store(), null)
                .andExpect(status().isNotFound());
        JsonNode list = data(send(get("/api/owner/reservations"), mine.store(), null).andExpect(status().isOk()));
        assertThat(list).isEmpty();

        assertThat(statusOf(id)).isEqualTo(ReservationStatus.REQUESTED);
    }

    @Test
    void removingTodayMenuItemWithActiveReservationIsConflict() throws Exception {
        Fixture f = fixture();
        reserve(f, "01012345678", "11:00", f.anchovy().getId(), 1);

        send(put("/api/owner/daily-menus/today/items"), f.store(),
                Map.of("menuItemIds", List.of(f.japchaeMenu().getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DAILY_MENU_ITEM_IN_USE"));
    }

    @Test
    void removingTodayMenuItemInEndedReservationIsAlsoConflictButOthersCanGo() throws Exception {
        Fixture f = fixture();
        Long id = reserve(f, "01012345678", "11:00", f.anchovy().getId(), 1);
        send(post("/api/owner/reservations/" + id + "/reject"), f.store(), Map.of("reason", "SOLD_OUT"))
                .andExpect(status().isOk());

        // 거절된 예약도 예약 항목이 오늘 메뉴 항목을 참조하므로 뺄 수 없다(500이 아니라 409).
        send(put("/api/owner/daily-menus/today/items"), f.store(),
                Map.of("menuItemIds", List.of(f.japchaeMenu().getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DAILY_MENU_ITEM_IN_USE"));
        // 예약이 없는 반찬은 뺄 수 있다.
        send(put("/api/owner/daily-menus/today/items"), f.store(),
                Map.of("menuItemIds", List.of(f.anchovyMenu().getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1));
    }
}
