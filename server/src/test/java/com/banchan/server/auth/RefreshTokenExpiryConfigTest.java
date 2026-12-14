package com.banchan.server.auth;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@TestPropertySource(properties = "app.auth.refresh-token-days=7")
class RefreshTokenExpiryConfigTest extends AuthTestSupport {

    @Autowired AuthService authService;
    @Autowired InviteService inviteService;

    @Test
    void refreshTokenExpiryFollowsConfiguredDays() {
        kakaoUser("kt-days", 1021L, "기간");
        authService.login("kt-days", codeOf(inviteService.issue(newStore().getId())));

        assertThat(refreshTokenRepository.findAll()).singleElement().satisfies(t ->
                assertThat(t.getExpiresAt()).isEqualTo(LocalDateTime.of(2026, 12, 9, 12, 0).plusDays(7)));
    }
}
