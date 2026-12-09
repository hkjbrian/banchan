package com.banchan.server.auth;

import com.banchan.server.common.BusinessException;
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
