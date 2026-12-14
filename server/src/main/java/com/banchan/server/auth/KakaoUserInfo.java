package com.banchan.server.auth;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record KakaoUserInfo(
        Long id,
        @JsonProperty("kakao_account") KakaoAccount kakaoAccount
) {

    static final String DEFAULT_NICKNAME = "사장님";

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record KakaoAccount(String email, Profile profile) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Profile(String nickname) {
    }

    public String nickname() {
        if (kakaoAccount == null || kakaoAccount.profile() == null) {
            return DEFAULT_NICKNAME;
        }
        String nickname = kakaoAccount.profile().nickname();
        return nickname == null || nickname.isBlank() ? DEFAULT_NICKNAME : nickname;
    }
}
