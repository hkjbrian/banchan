package com.banchan.server.auth;

import com.banchan.server.common.BusinessException;
import com.banchan.server.common.CommonErrorCode;
import com.banchan.server.common.ErrorCode;
import com.banchan.server.store.Store;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

class AuthServiceTest extends AuthTestSupport {

    @Autowired AuthService authService;
    @Autowired InviteService inviteService;

    private void assertRejectedWith(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    @Test
    void loginWithValidInviteJoinsStore() {
        Store store = newStore();
        String code = codeOf(inviteService.issue(store.getId()));
        kakaoUser("kt-1", 1001L, "김사장");

        TokenResponse token = authService.login("kt-1", code);

        assertThat(token.role()).isEqualTo("OWNER");
        assertThat(token.storeId()).isEqualTo(store.getId());
        assertThat(token.accessToken()).isNotBlank();
        assertThat(token.refreshToken()).isNotBlank();
        assertThat(inviteRepository.findAll()).singleElement()
                .satisfies(invite -> assertThat(invite.getUsedAt()).isNotNull());
        assertThat(ownerRepository.findByKakaoId(1001L)).isPresent();
    }

    @Test
    void loginWithoutInviteAndNoStoreIsRejected() {
        kakaoUser("kt-2", 1002L, "이사장");

        assertRejectedWith(() -> authService.login("kt-2", null), AuthErrorCode.OWNER_NOT_INVITED);
        assertThat(ownerRepository.count()).isZero();
    }

    @Test
    void returningOwnerLogsInWithoutInvite() {
        Store store = newStore();
        String code = codeOf(inviteService.issue(store.getId()));
        kakaoUser("kt-3", 1003L, "박사장");
        authService.login("kt-3", code);

        TokenResponse again = authService.login("kt-3", null);

        assertThat(again.role()).isEqualTo("OWNER");
        assertThat(again.storeId()).isEqualTo(store.getId());
        assertThat(ownerRepository.count()).isEqualTo(1);
    }

    @Test
    void expiredInviteIsRejected() {
        Store store = newStore();
        String code = codeOf(inviteService.issue(store.getId()));
        kakaoUser("kt-4", 1004L, "최사장");
        clock.setNow(LocalDateTime.of(2026, 12, 9, 12, 0).plusDays(7).plusMinutes(1));

        assertRejectedWith(() -> authService.login("kt-4", code), AuthErrorCode.INVITE_EXPIRED);
        assertThat(ownerRepository.count()).isZero();
    }

    @Test
    void usedInviteIsRejected() {
        Store store = newStore();
        String code = codeOf(inviteService.issue(store.getId()));
        kakaoUser("kt-5", 1005L, "정사장");
        kakaoUser("kt-6", 1006L, "강사장");
        authService.login("kt-5", code);

        assertRejectedWith(() -> authService.login("kt-6", code), AuthErrorCode.INVITE_ALREADY_USED);
        assertThat(ownerRepository.count()).isEqualTo(1);
    }

    @Test
    void tokenFromAnotherKakaoAppIsRejected() {
        Store store = newStore();
        String code = codeOf(inviteService.issue(store.getId()));
        kakaoUser("kt-x", 1020L, "타앱");
        given(kakaoApiClient.getTokenAppId("kt-x")).willReturn("999999");

        assertRejectedWith(() -> authService.login("kt-x", code), AuthErrorCode.KAKAO_AUTH_FAILED);
        assertThat(ownerRepository.count()).isZero();
    }

    @Test
    void tokenFromAnotherKakaoAppCannotLoginAsOperator() {
        kakaoUser("kt-xop", OPERATOR_KAKAO_ID, "운영자");
        given(kakaoApiClient.getTokenAppId("kt-xop")).willReturn("999999");

        assertRejectedWith(() -> authService.login("kt-xop", null), AuthErrorCode.KAKAO_AUTH_FAILED);
        assertThat(ownerRepository.count()).isZero();
    }

    @Test
    void unknownInviteIsRejected() {
        kakaoUser("kt-7", 1007L, "윤사장");

        assertRejectedWith(() -> authService.login("kt-7", "no-such-code"), AuthErrorCode.INVITE_NOT_FOUND);
    }

    @Test
    void ownerOfAnotherStoreCannotUseInviteOfDifferentStore() {
        Store first = newStore();
        Store second = newStore();
        kakaoUser("kt-8", 1008L, "한사장");
        authService.login("kt-8", codeOf(inviteService.issue(first.getId())));
        String otherCode = codeOf(inviteService.issue(second.getId()));

        assertRejectedWith(() -> authService.login("kt-8", otherCode), AuthErrorCode.ALREADY_JOINED_OTHER_STORE);
        assertThat(inviteRepository.findAll()).filteredOn(i -> i.getUsedAt() == null).hasSize(1);
    }

    @Test
    void operatorKakaoIdGetsOperatorRole() {
        kakaoUser("kt-op", OPERATOR_KAKAO_ID, "운영자");

        TokenResponse token = authService.login("kt-op", null);

        assertThat(token.role()).isEqualTo("OPERATOR");
        assertThat(token.storeId()).isNull();
        assertThat(ownerRepository.count()).isEqualTo(1);
    }

    @Test
    void refreshRotatesToken() {
        Store store = newStore();
        kakaoUser("kt-9", 1009L, "오사장");
        TokenResponse first = authService.login("kt-9", codeOf(inviteService.issue(store.getId())));

        TokenResponse second = authService.refresh(first.refreshToken());

        assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
        assertThat(second.role()).isEqualTo("OWNER");
        assertThat(second.storeId()).isEqualTo(store.getId());
        assertRejectedWith(() -> authService.refresh(first.refreshToken()), CommonErrorCode.UNAUTHORIZED);
        assertThat(authService.refresh(second.refreshToken()).accessToken()).isNotBlank();
    }

    @Test
    void expiredRefreshTokenIsRejected() {
        Store store = newStore();
        kakaoUser("kt-10", 1010L, "서사장");
        TokenResponse token = authService.login("kt-10", codeOf(inviteService.issue(store.getId())));
        clock.setNow(LocalDateTime.of(2026, 12, 9, 12, 0).plusDays(30).plusMinutes(1));

        assertRejectedWith(() -> authService.refresh(token.refreshToken()), CommonErrorCode.UNAUTHORIZED);
    }

    @Test
    void logoutRevokesRefreshTokens() {
        Store store = newStore();
        kakaoUser("kt-11", 1011L, "신사장");
        TokenResponse token = authService.login("kt-11", codeOf(inviteService.issue(store.getId())));
        Long ownerId = ownerRepository.findByKakaoId(1011L).orElseThrow().getId();

        authService.logout(ownerId);

        assertRejectedWith(() -> authService.refresh(token.refreshToken()), CommonErrorCode.UNAUTHORIZED);
    }
}
