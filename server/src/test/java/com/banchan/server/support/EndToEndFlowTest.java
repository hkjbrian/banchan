package com.banchan.server.support;

import com.banchan.server.auth.KakaoApiClient;
import com.banchan.server.auth.KakaoUserInfo;
import com.banchan.server.notification.NotificationOutbox;
import com.banchan.server.notification.NotificationOutboxRepository;
import com.banchan.server.notification.NotificationType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import javax.sql.DataSource;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 시드한 첫 가게로 사장님 초대부터 픽업 완료까지, 서비스 지름길 없이 HTTP로만 한 바퀴 돈다. */
@AutoConfigureMockMvc
class EndToEndFlowTest extends IntegrationTestSupport {

    private static final String KAKAO_APP_ID = "424242";
    private static final String CUSTOMER_NAME = "E2E손님";
    private static final String CUSTOMER_PHONE = "010-4321-8765";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired DataSource dataSource;
    @Autowired JdbcTemplate jdbc;
    @Autowired NotificationOutboxRepository outboxRepository;
    @MockitoBean KakaoApiClient kakaoApiClient;

    @BeforeEach
    void start() {
        clock.setNow(LocalDateTime.of(2026, 12, 10, 9, 0)); // 목요일 09:00
        SeedScriptTest.runSeed(dataSource);
    }

    @Test
    void 시드_가게에서_초대_로그인부터_픽업_완료까지() throws Exception {
        long storeId = jdbc.queryForObject("select id from store where slug = ?", Long.class, SeedScriptTest.SLUG);

        // 1. 운영자가 초대를 만들고, 사장님이 그 코드로 로그인한다.
        kakaoUser("operator-token", 9001L, "운영자");
        String operatorToken = json(post("/api/auth/kakao"), null,
                Map.of("kakaoAccessToken", "operator-token")).get("data").get("accessToken").asText();
        String inviteUrl = json(post("/api/admin/stores/" + storeId + "/invites"), operatorToken, null)
                .get("data").get("inviteUrl").asText();
        String inviteCode = inviteUrl.substring(inviteUrl.indexOf("code=") + "code=".length());

        kakaoUser("owner-token", 7777L, "사장님");
        JsonNode login = json(post("/api/auth/kakao"), null,
                Map.of("kakaoAccessToken", "owner-token", "inviteCode", inviteCode)).get("data");
        assertThat(login.get("role").asText()).isEqualTo("OWNER");
        assertThat(login.get("storeId").asLong()).isEqualTo(storeId);
        String ownerToken = login.get("accessToken").asText();

        // 2. 시드된 반찬 중 3개로 오늘 메뉴를 만들고 공개한다.
        Map<String, Long> menuItemIds = new LinkedHashMap<>();
        json(get("/api/owner/menu-items"), ownerToken, null).get("data")
                .forEach(item -> menuItemIds.put(item.get("name").asText(), item.get("id").asLong()));
        assertThat(menuItemIds).containsKeys("멸치볶음", "잡채", "소불고기");

        json(post("/api/owner/daily-menus/today"), ownerToken, Map.of("menuItemIds",
                List.of(menuItemIds.get("멸치볶음"), menuItemIds.get("잡채"), menuItemIds.get("소불고기"))));
        JsonNode published = json(post("/api/owner/daily-menus/today/publish"), ownerToken, null).get("data");
        assertThat(published.get("published").asBoolean()).isTrue();

        // 3. 손님이 오늘 메뉴를 본다.
        JsonNode today = json(get("/api/stores/sample-banchan/today"), null, null).get("data");
        assertThat(today.get("openToday").asBoolean()).isTrue();
        assertThat(today.get("menuPublished").asBoolean()).isTrue();
        Map<String, Long> todayIds = dailyMenuItemIdsByName(today);
        assertThat(todayIds).containsOnlyKeys("멸치볶음", "잡채", "소불고기");
        assertThat(today.get("pickupSlots")).isNotEmpty();
        String pickupTime = today.get("pickupSlots").get(0).asText();

        // 4. 손님이 예약한다(멸치볶음 2, 잡채 1).
        JsonNode created = json(post("/api/stores/sample-banchan/reservations"), null, Map.of(
                "customerName", CUSTOMER_NAME,
                "phone", CUSTOMER_PHONE,
                "pickupTime", pickupTime,
                "privacyConsent", true,
                "items", List.of(
                        Map.of("dailyMenuItemId", todayIds.get("멸치볶음"), "quantity", 2),
                        Map.of("dailyMenuItemId", todayIds.get("잡채"), "quantity", 1)))).get("data");
        String reservationToken = created.get("reservationToken").asText();
        assertThat(created.get("status").asText()).isEqualTo("REQUESTED");

        // 5. 사장님 목록에 REQUESTED로 보인다.
        JsonNode mine = findOwnerReservation(ownerToken);
        assertThat(mine.get("status").asText()).isEqualTo("REQUESTED");
        long reservationId = mine.get("id").asLong();

        // 6. 사장님이 잡채는 0으로 줄여 일부 확인하고 잡채를 품절로 돌린다.
        JsonNode detail = json(get("/api/owner/reservations/" + reservationId), ownerToken, null).get("data");
        List<Map<String, Object>> lines = new ArrayList<>();
        for (JsonNode item : detail.get("items")) {
            boolean japchae = item.get("name").asText().equals("잡채");
            lines.add(Map.of("reservationItemId", item.get("reservationItemId").asLong(),
                    "confirmedQuantity", japchae ? 0 : item.get("requestedQuantity").asInt()));
        }
        json(post("/api/owner/reservations/" + reservationId + "/confirm"), ownerToken,
                Map.of("items", lines, "markSoldOutDailyMenuItemIds", List.of(todayIds.get("잡채"))));

        // 7. 손님은 확인된 예약과 줄어든 수량을 본다.
        JsonNode view = json(get("/api/reservations/" + reservationToken), null, null).get("data");
        assertThat(view.get("status").asText()).isEqualTo("CONFIRMED");
        Map<String, Integer> confirmed = new LinkedHashMap<>();
        view.get("items").forEach(item -> confirmed.put(item.get("name").asText(), item.get("confirmedQuantity").asInt()));
        assertThat(confirmed).containsEntry("멸치볶음", 2).containsEntry("잡채", 0);

        // 8. 잡채는 이제 오늘 메뉴에서 품절이다.
        JsonNode todayAfter = json(get("/api/stores/sample-banchan/today"), null, null).get("data");
        assertThat(soldOutFlags(todayAfter)).containsEntry("잡채", true).containsEntry("멸치볶음", false);

        // 9. 사장님이 픽업 완료 처리한다.
        JsonNode pickedUp = json(post("/api/owner/reservations/" + reservationId + "/pickup"), ownerToken, null).get("data");
        assertThat(pickedUp.get("status").asText()).isEqualTo("PICKED_UP");

        // 10. 알림은 이 예약 것만, 만들어진 순서대로.
        List<NotificationType> types = outboxRepository.findAll().stream()
                .filter(outbox -> outbox.getReservationId().equals(reservationId))
                .sorted(Comparator.comparing(NotificationOutbox::getId))
                .map(NotificationOutbox::getType)
                .toList();
        assertThat(types).containsExactly(NotificationType.CUSTOMER_RECEIVED,
                NotificationType.OWNER_NEW_RESERVATION, NotificationType.CUSTOMER_PARTIALLY_CONFIRMED);
    }

    private void kakaoUser(String accessToken, long kakaoId, String nickname) {
        given(kakaoApiClient.getTokenAppId(accessToken)).willReturn(KAKAO_APP_ID);
        given(kakaoApiClient.getUserInfo(accessToken)).willReturn(
                new KakaoUserInfo(kakaoId, new KakaoUserInfo.KakaoAccount(null, new KakaoUserInfo.Profile(nickname))));
    }

    private JsonNode findOwnerReservation(String ownerToken) throws Exception {
        for (JsonNode reservation : json(get("/api/owner/reservations"), ownerToken, null).get("data")) {
            if (reservation.get("customerName").asText().equals(CUSTOMER_NAME)
                    && reservation.get("phone").asText().replace("-", "").equals(CUSTOMER_PHONE.replace("-", ""))) {
                return reservation;
            }
        }
        throw new AssertionError("사장님 목록에 방금 예약이 없다");
    }

    private static Map<String, Long> dailyMenuItemIdsByName(JsonNode today) {
        Map<String, Long> ids = new LinkedHashMap<>();
        today.get("categories").forEach(group -> group.get("items")
                .forEach(item -> ids.put(item.get("name").asText(), item.get("dailyMenuItemId").asLong())));
        return ids;
    }

    private static Map<String, Boolean> soldOutFlags(JsonNode today) {
        Map<String, Boolean> flags = new LinkedHashMap<>();
        today.get("categories").forEach(group -> group.get("items")
                .forEach(item -> flags.put(item.get("name").asText(), item.get("soldOut").asBoolean())));
        return flags;
    }

    /** 2xx를 기대하고 호출해 본문 JSON을 돌려준다. */
    private JsonNode json(MockHttpServletRequestBuilder request, String bearerToken, Object body) throws Exception {
        if (bearerToken != null) {
            request.header("Authorization", "Bearer " + bearerToken);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        ResultActions result = mvc.perform(request);
        int httpStatus = result.andReturn().getResponse().getStatus();
        String content = result.andReturn().getResponse().getContentAsString();
        assertThat(httpStatus).as(request.buildRequest(new org.springframework.mock.web.MockServletContext())
                .getRequestURI() + " -> " + content).isBetween(200, 299);
        return objectMapper.readTree(content);
    }
}
