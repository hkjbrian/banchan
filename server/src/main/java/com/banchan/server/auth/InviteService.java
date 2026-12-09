package com.banchan.server.auth;

import com.banchan.server.common.BusinessException;
import com.banchan.server.store.Store;
import com.banchan.server.store.StoreErrorCode;
import com.banchan.server.store.StoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class InviteService {

    private final StoreRepository storeRepository;
    private final OwnerInviteRepository inviteRepository;
    private final Clock clock;

    @Value("${app.base-url}")
    private String baseUrl;

    @Transactional
    public InviteResponse issue(Long storeId) {
        Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new BusinessException(StoreErrorCode.STORE_NOT_FOUND));
        String code = TokenHasher.newSecret();
        OwnerInvite invite = inviteRepository.save(
                OwnerInvite.issue(store, TokenHasher.sha256Hex(code), LocalDateTime.now(clock)));
        return new InviteResponse(baseUrl + "/owner/join?code=" + code, invite.getExpiresAt());
    }

    public record InviteResponse(String inviteUrl, LocalDateTime expiresAt) {
    }
}
