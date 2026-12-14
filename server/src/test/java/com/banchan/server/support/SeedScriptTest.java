package com.banchan.server.support;

import com.banchan.server.store.Store;
import com.banchan.server.store.StoreRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SeedScriptTest extends IntegrationTestSupport {

    static final String SLUG = "sample-banchan";
    private static final String SEED_PATH = "scripts/seed/sample-store.sql"; // Gradle 프로젝트(server/) 기준

    @Autowired DataSource dataSource;
    @Autowired JdbcTemplate jdbc;
    @Autowired StoreRepository storeRepository;

    /** 실제 시드 파일을 그대로 실행한다. */
    static void runSeed(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection,
                    new EncodedResource(new FileSystemResource(SEED_PATH), StandardCharsets.UTF_8));
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private int menuItemCount() {
        return jdbc.queryForObject("""
                select count(*) from menu_item m join store s on s.id = m.store_id where s.slug = ?""",
                Integer.class, SLUG);
    }

    @Test
    void 시드를_두_번_돌려도_가게는_하나고_반찬_수는_같다() {
        runSeed(dataSource);
        int first = menuItemCount();
        runSeed(dataSource);

        assertThat(jdbc.queryForObject("select count(*) from store where slug = ?", Integer.class, SLUG)).isEqualTo(1);
        assertThat(first).isEqualTo(18);
        assertThat(menuItemCount()).isEqualTo(first);
    }

    @Test
    void 가게_정보가_시드와_같다() {
        runSeed(dataSource);

        Store store = storeRepository.findBySlug(SLUG).orElseThrow();
        assertThat(store.getName()).isEqualTo("샘플반찬");
        assertThat(store.getPhone()).isEqualTo("02-000-0000");
        assertThat(store.getOpenTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(store.getCloseTime()).isEqualTo(LocalTime.of(20, 0));
        assertThat(store.getBusinessDays()).containsExactlyInAnyOrder(DayOfWeek.MONDAY, DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY);
    }

    @Test
    void 분류와_가격이_시드와_같다() {
        runSeed(dataSource);

        Map<String, Map<String, Object>> byName = new java.util.HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                select m.name, m.price, m.category, m.display_order, m.active
                from menu_item m join store s on s.id = m.store_id where s.slug = ?""", SLUG)) {
            byName.put((String) row.get("name"), row);
        }

        assertRow(byName, "소불고기", 12_000, "TODAY_SPECIAL", 1);
        assertRow(byName, "미역국", 7_000, "SOUP", 1);
        assertRow(byName, "잡채", 6_000, "MAIN", 1);
        assertRow(byName, "시금치나물", 4_000, "NAMUL", 1);
        assertRow(byName, "멸치볶음", 4_000, "DRIED", 1);
        assertRow(byName, "새우튀김", 10_000, "FRIED", 2);
        assertThat(byName.values()).allSatisfy(row -> assertThat((Boolean) (row.get("active"))).isTrue());
        assertThat(List.copyOf(byName.keySet())).allSatisfy(name -> assertThat(name.length()).isLessThanOrEqualTo(30));
    }

    private static void assertRow(Map<String, Map<String, Object>> byName, String name, long price,
                                  String category, int displayOrder) {
        Map<String, Object> row = byName.get(name);
        assertThat(row).as(name).isNotNull();
        assertThat(((Number) row.get("price")).longValue()).as(name + " price").isEqualTo(price);
        assertThat(row.get("category")).as(name + " category").isEqualTo(category);
        assertThat(((Number) row.get("display_order")).intValue()).as(name + " order").isEqualTo(displayOrder);
    }
}
