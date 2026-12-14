package com.banchan.server.reservation;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Collection;
import java.util.Optional;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    /** 사장님 처리용. 손님 취소·스케줄러와 동시에 바꾸지 않도록 행을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Reservation> findByIdAndStoreId(Long id, Long storeId);

    /** 손님 취소용. 사장님 처리와 동시에 바꾸지 않도록 행을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Reservation> findByAccessTokenHash(String accessTokenHash);

    /** 손님 조회용. 잠그지 않아 사장님 처리를 막지 않는다. */
    @EntityGraph(attributePaths = {"store", "items"})
    Optional<Reservation> findWithItemsByAccessTokenHash(String accessTokenHash);

    /** 같은 가게·같은 번호의 진행 중 예약 수(장난 예약 제한). */
    long countByStoreIdAndPhoneAndStatusIn(Long storeId, String phone, Collection<ReservationStatus> statuses);

    /** 같은 가게·같은 번호의 특정 상태 예약 수(안 옴 횟수 표시). */
    long countByStoreIdAndPhoneAndStatus(Long storeId, String phone, ReservationStatus status);
}
