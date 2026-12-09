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

@Getter
@Entity
@Table(name = "owner")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Owner extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "kakao_id", nullable = false, unique = true)
    private Long kakaoId;

    @Column(nullable = false, length = 100)
    private String nickname;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id")
    private Store store;

    public static Owner create(Long kakaoId, String nickname) {
        Owner owner = new Owner();
        owner.kakaoId = kakaoId;
        owner.nickname = nickname;
        return owner;
    }

    public void joinStore(Store target) {
        if (store != null && !store.getId().equals(target.getId())) {
            throw new BusinessException(AuthErrorCode.ALREADY_JOINED_OTHER_STORE);
        }
        this.store = target;
    }

    public boolean hasStore() {
        return store != null;
    }

    public Long storeId() {
        return store == null ? null : store.getId();
    }
}
