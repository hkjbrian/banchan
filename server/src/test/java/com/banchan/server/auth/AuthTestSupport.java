package com.banchan.server.auth;

import com.banchan.server.store.Store;
import com.banchan.server.store.StoreRepository;
import com.banchan.server.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;

import static org.mockito.BDDMockito.given;

abstract class AuthTestSupport extends IntegrationTestSupport {

    static final long OPERATOR_KAKAO_ID = 9001L;
    static final String KAKAO_APP_ID = "424242";

    @MockitoBean KakaoApiClient kakaoApiClient;

    @Autowired StoreRepository storeRepository;
    @Autowired OwnerRepository ownerRepository;
    @Autowired OwnerInviteRepository inviteRepository;
    @Autowired RefreshTokenRepository refreshTokenRepository;

    @BeforeEach
    void cleanAuthTables() {
        refreshTokenRepository.deleteAll();
        inviteRepository.deleteAll();
        ownerRepository.deleteAll();
    }

    Store newStore() {
        return storeRepository.save(Store.create("반찬가게", "shop-" + UUID.randomUUID().toString().substring(0, 8),
                "02-123-4567", LocalTime.of(9, 0), LocalTime.of(19, 30), Set.of(DayOfWeek.MONDAY)));
    }

    void kakaoUser(String accessToken, long kakaoId, String nickname) {
        given(kakaoApiClient.getTokenAppId(accessToken)).willReturn(KAKAO_APP_ID);
        given(kakaoApiClient.getUserInfo(accessToken)).willReturn(
                new KakaoUserInfo(kakaoId, new KakaoUserInfo.KakaoAccount(null, new KakaoUserInfo.Profile(nickname))));
    }

    static String codeOf(InviteService.InviteResponse invite) {
        String url = invite.inviteUrl();
        return url.substring(url.indexOf("code=") + "code=".length());
    }
}
