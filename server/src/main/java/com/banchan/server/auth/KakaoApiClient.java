package com.banchan.server.auth;

import com.banchan.server.common.BusinessException;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class KakaoApiClient {

    private final RestClient restClient;

    /** 타임아웃은 spring.http.client.* 설정을 따른다. */
    public KakaoApiClient(RestClient.Builder restClientBuilder) {
        this.restClient = restClientBuilder
                .baseUrl("https://kapi.kakao.com")
                .build();
    }

    /** 토큰이 발급된 카카오 앱의 id를 돌려준다. */
    public String getTokenAppId(String kakaoAccessToken) {
        AccessTokenInfo info;
        try {
            info = restClient.get()
                    .uri("/v1/user/access_token_info")
                    .header("Authorization", "Bearer " + kakaoAccessToken)
                    .retrieve()
                    .body(AccessTokenInfo.class);
        } catch (HttpClientErrorException e) {
            throw new BusinessException(AuthErrorCode.KAKAO_AUTH_FAILED);
        } catch (Exception e) {
            throw new BusinessException(AuthErrorCode.KAKAO_API_ERROR);
        }
        if (info == null || info.appId() == null) {
            throw new BusinessException(AuthErrorCode.KAKAO_API_ERROR);
        }
        return String.valueOf(info.appId());
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AccessTokenInfo(@JsonProperty("app_id") Long appId) {
    }

    public KakaoUserInfo getUserInfo(String kakaoAccessToken) {
        KakaoUserInfo userInfo;
        try {
            userInfo = restClient.get()
                    .uri("/v2/user/me")
                    .header("Authorization", "Bearer " + kakaoAccessToken)
                    .retrieve()
                    .body(KakaoUserInfo.class);
        } catch (HttpClientErrorException e) {
            throw new BusinessException(AuthErrorCode.KAKAO_AUTH_FAILED);
        } catch (Exception e) {
            throw new BusinessException(AuthErrorCode.KAKAO_API_ERROR);
        }
        if (userInfo == null || userInfo.id() == null) {
            throw new BusinessException(AuthErrorCode.KAKAO_API_ERROR);
        }
        return userInfo;
    }
}
