package com.banchan.server.auth;

import com.banchan.server.store.Store;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class AuthControllerTest extends AuthTestSupport {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired InviteService inviteService;
    @Autowired AuthService authService;

    private JsonNode loginAsNewOwner(String kakaoToken, long kakaoId) throws Exception {
        Store store = newStore();
        kakaoUser(kakaoToken, kakaoId, "김사장");
        String body = objectMapper.writeValueAsString(java.util.Map.of(
                "kakaoAccessToken", kakaoToken, "inviteCode", codeOf(inviteService.issue(store.getId()))));
        String response = mvc.perform(post("/api/auth/kakao").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("OWNER"))
                .andExpect(jsonPath("$.data.storeId").value(store.getId()))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("data");
    }

    @Test
    void kakaoLoginReturnsTokens() throws Exception {
        JsonNode data = loginAsNewOwner("ct-1", 2001L);

        assertThat(data.get("accessToken").asText()).isNotBlank();
        assertThat(data.get("refreshToken").asText()).isNotBlank();
    }

    @Test
    void kakaoLoginWithoutInviteIsForbidden() throws Exception {
        kakaoUser("ct-2", 2002L, "이사장");

        mvc.perform(post("/api/auth/kakao").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kakaoAccessToken\":\"ct-2\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("OWNER_NOT_INVITED"));
    }

    @Test
    void kakaoLoginWithTokenOfAnotherAppIsUnauthorized() throws Exception {
        kakaoUser("ct-x", 2010L, "타앱");
        org.mockito.BDDMockito.given(kakaoApiClient.getTokenAppId("ct-x")).willReturn("999999");

        mvc.perform(post("/api/auth/kakao").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kakaoAccessToken\":\"ct-x\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("KAKAO_AUTH_FAILED"));
        assertThat(ownerRepository.count()).isZero();
    }

    @Test
    void kakaoLoginWithBlankTokenIsBadRequest() throws Exception {
        mvc.perform(post("/api/auth/kakao").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"kakaoAccessToken\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    void refreshRotatesAndRejectsOldToken() throws Exception {
        JsonNode first = loginAsNewOwner("ct-3", 2003L);
        String oldRefresh = first.get("refreshToken").asText();

        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + oldRefresh + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty());
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + oldRefresh + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void refreshWithBlankTokenIsBadRequest() throws Exception {
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void logoutRequiresTokenAndRevokesRefresh() throws Exception {
        JsonNode data = loginAsNewOwner("ct-4", 2004L);

        mvc.perform(post("/api/auth/logout")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/logout")
                        .header("Authorization", "Bearer " + data.get("accessToken").asText()))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + data.get("refreshToken").asText() + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void operatorIssuesInviteForStore() throws Exception {
        Store store = newStore();
        kakaoUser("ct-op", OPERATOR_KAKAO_ID, "운영자");
        String operatorToken = authService.login("ct-op", null).accessToken();

        mvc.perform(post("/api/admin/stores/{id}/invites", store.getId())
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.inviteUrl").value(
                        org.hamcrest.Matchers.startsWith("http://localhost:5173/owner/join?code=")))
                .andExpect(jsonPath("$.data.expiresAt").isNotEmpty());
    }

    @Test
    void inviteForUnknownStoreIsNotFound() throws Exception {
        kakaoUser("ct-op2", OPERATOR_KAKAO_ID, "운영자");
        String operatorToken = authService.login("ct-op2", null).accessToken();

        mvc.perform(post("/api/admin/stores/{id}/invites", 999_999L)
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("STORE_NOT_FOUND"));
    }
}
