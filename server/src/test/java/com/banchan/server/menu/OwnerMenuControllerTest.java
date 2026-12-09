package com.banchan.server.menu;

import com.banchan.server.auth.JwtProvider;
import com.banchan.server.auth.Role;
import com.banchan.server.store.Store;
import com.banchan.server.store.StoreRepository;
import com.banchan.server.support.IntegrationTestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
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
class OwnerMenuControllerTest extends IntegrationTestSupport {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired JwtProvider jwtProvider;
    @Autowired StoreRepository storeRepository;
    @Autowired MenuItemRepository menuItemRepository;
    @Autowired DailyMenuRepository dailyMenuRepository;

    private Store newStore() {
        return storeRepository.save(MenuTestFixtures.store("menu-" + UUID.randomUUID().toString().substring(0, 8)));
    }

    private String ownerToken(Store store) {
        return "Bearer " + jwtProvider.generateAccessToken(1L, Role.OWNER, store.getId());
    }

    private MenuItem item(Store store, String name, MenuCategory category, int order) {
        return menuItemRepository.save(MenuItem.create(store, name, 5_000L, category, order));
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

    @Test
    void createsMenuItemWithCreatedStatus() throws Exception {
        Store store = newStore();

        send(post("/api/owner/menu-items"), store,
                Map.of("name", "제육볶음", "price", 10000, "category", "MAIN", "displayOrder", 1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("제육볶음"))
                .andExpect(jsonPath("$.data.active").value(true));
    }

    @Test
    void invalidMenuItemInputIsBadRequest() throws Exception {
        Store store = newStore();

        send(post("/api/owner/menu-items"), store, Map.of("name", " ", "price", 10000, "category", "MAIN"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        send(post("/api/owner/menu-items"), store, Map.of("name", "나물", "price", 0, "category", "NAMUL"))
                .andExpect(status().isBadRequest());
        send(post("/api/owner/menu-items"), store, Map.of("name", "나물", "price", 1000))
                .andExpect(status().isBadRequest());
        send(post("/api/owner/menu-items"), store, Map.of("name", "가".repeat(31), "price", 1000, "category", "NAMUL"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void menuItemsSortedByCategoryThenOrder() throws Exception {
        Store store = newStore();
        item(store, "튀김B", MenuCategory.FRIED, 2);
        item(store, "국", MenuCategory.SOUP, 5);
        item(store, "튀김A", MenuCategory.FRIED, 1);
        item(store, "나물", MenuCategory.NAMUL, 1);

        JsonNode items = data(send(get("/api/owner/menu-items"), store, null).andExpect(status().isOk()));

        assertThat(items).extracting(n -> n.get("name").asText()).containsExactly("국", "나물", "튀김A", "튀김B");
    }

    @Test
    void partialUpdateKeepsOtherFieldsAndCanDeactivate() throws Exception {
        Store store = newStore();
        MenuItem menuItem = item(store, "멸치볶음", MenuCategory.STIR_FRIED, 3);

        send(patch("/api/owner/menu-items/" + menuItem.getId()), store, Map.of("price", 7000, "active", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("멸치볶음"))
                .andExpect(jsonPath("$.data.price").value(7000))
                .andExpect(jsonPath("$.data.displayOrder").value(3))
                .andExpect(jsonPath("$.data.active").value(false));
    }

    @Test
    void ownerCannotEditOtherStoreMenuItem() throws Exception {
        Store mine = newStore();
        MenuItem others = item(newStore(), "남의 반찬", MenuCategory.MAIN, 1);

        send(patch("/api/owner/menu-items/" + others.getId()), mine, Map.of("price", 1))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MENU_ITEM_NOT_FOUND"));
    }

    @Test
    void todayMenuIsNotFoundBeforeCreation() throws Exception {
        send(get("/api/owner/daily-menus/today"), newStore(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("DAILY_MENU_NOT_FOUND"));
    }

    @Test
    void createTodayThenConflictOnSecondCreate() throws Exception {
        Store store = newStore();
        MenuItem soup = item(store, "국", MenuCategory.SOUP, 1);
        MenuItem main = item(store, "제육", MenuCategory.MAIN, 1);
        Map<String, Object> body = Map.of("menuItemIds", List.of(main.getId(), soup.getId()));

        JsonNode created = data(send(post("/api/owner/daily-menus/today"), store, body)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.published").value(false)));
        assertThat(created.get("items")).extracting(n -> n.get("name").asText()).containsExactly("국", "제육");

        send(post("/api/owner/daily-menus/today"), store, body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DAILY_MENU_ALREADY_EXISTS"));
    }

    @Test
    void createTodayWithOtherStoreItemIsNotFound() throws Exception {
        Store mine = newStore();
        MenuItem others = item(newStore(), "남의 반찬", MenuCategory.MAIN, 1);

        send(post("/api/owner/daily-menus/today"), mine, Map.of("menuItemIds", List.of(others.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MENU_ITEM_NOT_FOUND"));
    }

    @Test
    void createTodayWithoutIdsIsBadRequest() throws Exception {
        send(post("/api/owner/daily-menus/today"), newStore(), Map.of())
                .andExpect(status().isBadRequest());
    }

    @Test
    void copyPreviousCreatesTodayFromYesterday() throws Exception {
        Store store = newStore();
        List<MenuItem> items = List.of(item(store, "국", MenuCategory.SOUP, 1),
                item(store, "제육", MenuCategory.MAIN, 1), item(store, "나물", MenuCategory.NAMUL, 1));
        DailyMenu yesterday = DailyMenu.create(store, LocalDate.of(2026, 12, 8), items);
        yesterday.publish();
        dailyMenuRepository.save(yesterday);

        send(post("/api/owner/daily-menus/today/copy-previous"), store, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.menuDate").value("2026-12-09"))
                .andExpect(jsonPath("$.data.published").value(false))
                .andExpect(jsonPath("$.data.items.length()").value(3));
    }

    @Test
    void copyPreviousWhenTodayExistsIsConflict() throws Exception {
        Store store = newStore();
        MenuItem soup = item(store, "국", MenuCategory.SOUP, 1);
        dailyMenuRepository.save(DailyMenu.create(store, LocalDate.of(2026, 12, 8), List.of(soup)));
        dailyMenuRepository.save(DailyMenu.create(store, LocalDate.of(2026, 12, 9), List.of(soup)));

        send(post("/api/owner/daily-menus/today/copy-previous"), store, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DAILY_MENU_ALREADY_EXISTS"));
    }

    @Test
    void copyPreviousWithoutPreviousIsNotFound() throws Exception {
        send(post("/api/owner/daily-menus/today/copy-previous"), newStore(), null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NO_PREVIOUS_DAILY_MENU"));
    }

    @Test
    void replaceItemsKeepsSoldOutOfExistingAndPublishWorks() throws Exception {
        Store store = newStore();
        MenuItem soup = item(store, "국", MenuCategory.SOUP, 1);
        MenuItem main = item(store, "제육", MenuCategory.MAIN, 1);
        MenuItem namul = item(store, "나물", MenuCategory.NAMUL, 1);
        JsonNode created = data(send(post("/api/owner/daily-menus/today"), store,
                Map.of("menuItemIds", List.of(soup.getId(), main.getId()))));
        long soupDailyItemId = created.get("items").get(0).get("id").asLong();
        send(patch("/api/owner/daily-menu-items/" + soupDailyItemId), store, Map.of("soldOut", true))
                .andExpect(status().isOk());

        JsonNode replaced = data(send(put("/api/owner/daily-menus/today/items"), store,
                Map.of("menuItemIds", List.of(soup.getId(), namul.getId()))).andExpect(status().isOk()));

        assertThat(replaced.get("items")).extracting(n -> n.get("name").asText()).containsExactly("국", "나물");
        assertThat(replaced.get("items").get(0).get("soldOut").asBoolean()).isTrue();

        send(post("/api/owner/daily-menus/today/publish"), store, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.published").value(true));
    }

    @Test
    void toggleSoldOut() throws Exception {
        Store store = newStore();
        MenuItem soup = item(store, "국", MenuCategory.SOUP, 1);
        JsonNode created = data(send(post("/api/owner/daily-menus/today"), store,
                Map.of("menuItemIds", List.of(soup.getId()))));
        long dailyItemId = created.get("items").get(0).get("id").asLong();

        send(patch("/api/owner/daily-menu-items/" + dailyItemId), store, Map.of("soldOut", true))
                .andExpect(status().isOk());

        send(get("/api/owner/daily-menus/today"), store, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].soldOut").value(true));
    }

    @Test
    void ownerCannotToggleOtherStoreDailyMenuItem() throws Exception {
        Store mine = newStore();
        Store other = newStore();
        MenuItem soup = item(other, "국", MenuCategory.SOUP, 1);
        JsonNode created = data(send(post("/api/owner/daily-menus/today"), other,
                Map.of("menuItemIds", List.of(soup.getId()))));
        long dailyItemId = created.get("items").get(0).get("id").asLong();

        send(patch("/api/owner/daily-menu-items/" + dailyItemId), mine, Map.of("soldOut", true))
                .andExpect(status().isNotFound());
    }
}
