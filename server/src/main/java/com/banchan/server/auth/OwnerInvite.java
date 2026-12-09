package com.banchan.server.auth;

import com.banchan.server.common.BaseTimeEntity;
import com.banchan.server.common.BusinessException;
import com.banchan.server.store.Store;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Getter
@Entity
@Table(name = "owner_invite")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OwnerInvite extends BaseTimeEntity {

    static final int VALID_DAYS = 7;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Column(name = "code_hash", nullable = false, unique = true, length = 64)
    private String codeHash;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "used_at")
    private LocalDateTime usedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "used_by")
    private Owner usedBy;

    public static OwnerInvite issue(Store store, String codeHash, LocalDateTime now) {
        OwnerInvite invite = new OwnerInvite();
        invite.store = store;
        invite.codeHash = codeHash;
        invite.expiresAt = now.plusDays(VALID_DAYS);
        return invite;
    }

    public void use(Owner owner, LocalDateTime now) {
        if (usedAt != null) {
            throw new BusinessException(AuthErrorCode.INVITE_ALREADY_USED);
        }
        if (!now.isBefore(expiresAt)) {
            throw new BusinessException(AuthErrorCode.INVITE_EXPIRED);
        }
        this.usedAt = now;
        this.usedBy = owner;
    }
}
