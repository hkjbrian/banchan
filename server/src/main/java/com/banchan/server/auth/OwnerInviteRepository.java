package com.banchan.server.auth;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface OwnerInviteRepository extends JpaRepository<OwnerInvite, Long> {

    /** 같은 초대 코드로 동시에 가입하는 경우를 막기 위해 행을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<OwnerInvite> findByCodeHash(String codeHash);
}
