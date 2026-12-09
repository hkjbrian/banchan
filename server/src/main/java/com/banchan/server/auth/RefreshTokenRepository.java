package com.banchan.server.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    @Query("select t from RefreshToken t join fetch t.owner o left join fetch o.store where t.tokenHash = :hash")
    Optional<RefreshToken> findWithOwnerByTokenHash(@Param("hash") String hash);

    /** 삭제된 행 수를 돌려준다. 0이면 다른 요청이 먼저 회전시킨 토큰이다. */
    @Modifying
    @Query("delete from RefreshToken t where t.tokenHash = :hash")
    int deleteByTokenHash(@Param("hash") String hash);

    @Modifying
    @Query("delete from RefreshToken t where t.owner.id = :ownerId")
    void deleteAllByOwnerId(@Param("ownerId") Long ownerId);
}
