package com.banchan.server.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDateTime;

@SpringBootTest
@Testcontainers
@Import(TestClockConfig.class)
public abstract class IntegrationTestSupport {

    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withCommand("--character-set-server=utf8mb4", "--collation-server=utf8mb4_unicode_ci");

    static {
        MYSQL.start();
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("app.auth.jwt-secret", () -> "test-secret-test-secret-test-secret-0123456789");
        registry.add("app.auth.kakao-app-id", () -> "424242");
        registry.add("app.auth.operator-kakao-ids", () -> "9001");
        // 켜 두면 움직이는 테스트 시계 때문에 다른 테스트의 데이터를 바꾼다. 테스트는 runOnce()를 직접 부른다.
        registry.add("app.scheduler.enabled", () -> "false");
    }

    @Autowired
    protected MutableClock clock;

    @BeforeEach
    void resetClock() {
        clock.setNow(LocalDateTime.of(2026, 12, 9, 12, 0));
    }
}
