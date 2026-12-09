package com.banchan.server.auth;

import com.banchan.server.common.BusinessException;
import com.banchan.server.common.CommonErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final KakaoApiClient kakaoApiClient;
    private final OwnerRepository ownerRepository;
    private final OwnerInviteRepository inviteRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtProvider jwtProvider;
    private final AuthProperties properties;
    private final Clock clock;
    private final TransactionTemplate tx;

    public TokenResponse login(String kakaoAccessToken, @Nullable String inviteCode) {
        // 외부 호출은 트랜잭션 밖에서 한다.
        // 다른 카카오 앱에서 발급된 토큰의 재사용을 막기 위해 app_id를 먼저 확인한다.
        if (!properties.kakaoAppId().equals(kakaoApiClient.getTokenAppId(kakaoAccessToken))) {
            throw new BusinessException(AuthErrorCode.KAKAO_AUTH_FAILED);
        }
        KakaoUserInfo kakaoUser = kakaoApiClient.getUserInfo(kakaoAccessToken);
        return tx.execute(status -> loginInTransaction(kakaoUser, inviteCode));
    }

    public TokenResponse refresh(String refreshToken) {
        return tx.execute(status -> {
            String hash = TokenHasher.sha256Hex(refreshToken);
            RefreshToken stored = refreshTokenRepository.findWithOwnerByTokenHash(hash)
                    .orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
            if (stored.isExpiredAt(now())) {
                throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
            }
            // 동시에 같은 토큰으로 회전을 시도하면 한쪽만 삭제에 성공한다.
            if (refreshTokenRepository.deleteByTokenHash(hash) == 0) {
                throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
            }
            Owner owner = stored.getOwner();
            if (!properties.isOperator(owner.getKakaoId()) && !owner.hasStore()) {
                throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
            }
            return issueTokens(owner);
        });
    }

    public void logout(Long ownerId) {
        tx.executeWithoutResult(status -> refreshTokenRepository.deleteAllByOwnerId(ownerId));
    }

    private TokenResponse loginInTransaction(KakaoUserInfo kakaoUser, @Nullable String inviteCode) {
        Owner existing = ownerRepository.findByKakaoId(kakaoUser.id()).orElse(null);

        if (properties.isOperator(kakaoUser.id())) {
            Owner operator = existing != null ? existing : createOwner(kakaoUser);
            return issueTokens(operator);
        }
        if (inviteCode == null || inviteCode.isBlank()) {
            if (existing == null || !existing.hasStore()) {
                throw new BusinessException(AuthErrorCode.OWNER_NOT_INVITED);
            }
            return issueTokens(existing);
        }

        OwnerInvite invite = inviteRepository.findByCodeHash(TokenHasher.sha256Hex(inviteCode.trim()))
                .orElseThrow(() -> new BusinessException(AuthErrorCode.INVITE_NOT_FOUND));
        Owner owner = existing != null ? existing : createOwner(kakaoUser);
        owner.joinStore(invite.getStore());
        invite.use(owner, now());
        return issueTokens(owner);
    }

    private Owner createOwner(KakaoUserInfo kakaoUser) {
        return ownerRepository.save(Owner.create(kakaoUser.id(), kakaoUser.nickname()));
    }

    private TokenResponse issueTokens(Owner owner) {
        Role role = properties.isOperator(owner.getKakaoId()) ? Role.OPERATOR : Role.OWNER;
        Long storeId = owner.storeId();
        String refreshToken = TokenHasher.newSecret();
        refreshTokenRepository.save(RefreshToken.issue(owner, TokenHasher.sha256Hex(refreshToken), now(),
                properties.refreshTokenDays()));
        return new TokenResponse(jwtProvider.generateAccessToken(owner.getId(), role, storeId),
                refreshToken, role.name(), storeId);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
