package com.banchan.server.auth;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class SecurityRulesTest extends AuthTestSupport {

    @Autowired MockMvc mvc;
    @Autowired JwtProvider jwtProvider;

    private String bearer(Role role) {
        return "Bearer " + jwtProvider.generateAccessToken(1L, role, role == Role.OWNER ? 1L : null);
    }

    private void assertNotRejectedBySecurity(MvcResult result) {
        assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    @Test
    void ownerAreaWithoutTokenIsUnauthorized() throws Exception {
        mvc.perform(get("/api/owner/menu"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void ownerTokenCannotEnterAdminArea() throws Exception {
        mvc.perform(post("/api/admin/stores/1/invites").header("Authorization", bearer(Role.OWNER)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void operatorTokenCannotEnterOwnerArea() throws Exception {
        mvc.perform(get("/api/owner/menu").header("Authorization", bearer(Role.OPERATOR)))
                .andExpect(status().isForbidden());
    }

    @Test
    void ownerTokenPassesOwnerAreaSecurity() throws Exception {
        assertNotRejectedBySecurity(mvc.perform(get("/api/owner/menu")
                .header("Authorization", bearer(Role.OWNER))).andReturn());
    }

    @Test
    void publicPathsNeedNoToken() throws Exception {
        assertNotRejectedBySecurity(mvc.perform(get("/api/stores/x/today")).andReturn());
        assertNotRejectedBySecurity(mvc.perform(get("/api/reservations/some-token")).andReturn());
        assertNotRejectedBySecurity(mvc.perform(get("/actuator/health")).andReturn());
    }

    @Test
    void garbageTokenIsUnauthorized() throws Exception {
        mvc.perform(get("/api/owner/menu").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredAccessTokenIsUnauthorized() throws Exception {
        String token = jwtProvider.generateAccessToken(1L, Role.OWNER, 1L);
        clock.setNow(LocalDateTime.of(2026, 12, 9, 12, 0).plusMinutes(31));

        mvc.perform(get("/api/owner/menu").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void corsAllowsConfiguredWebOriginOnly() throws Exception {
        mvc.perform(options("/api/auth/refresh")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk());
        mvc.perform(options("/api/auth/refresh")
                        .header("Origin", "http://evil.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }
}
