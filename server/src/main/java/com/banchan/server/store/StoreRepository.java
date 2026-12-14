package com.banchan.server.store;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface StoreRepository extends JpaRepository<Store, Long> {

    Optional<Store> findBySlug(String slug);

    /** 예약 접수용. 같은 가게의 접수를 한 줄로 세워 번호별 진행 건수 제한이 뚫리지 않게 한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Store s where s.slug = :slug")
    Optional<Store> findLockedBySlug(@Param("slug") String slug);
}
