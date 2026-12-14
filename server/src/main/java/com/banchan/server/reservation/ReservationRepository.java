package com.banchan.server.reservation;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    /** 사장님 처리용. 손님 취소·스케줄러와 동시에 바꾸지 않도록 행을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Reservation> findByIdAndStoreId(Long id, Long storeId);

    /** 사장님 상세 조회용. 잠그지 않아 손님 취소·사장님 처리를 막지 않는다. */
    @EntityGraph(attributePaths = {"items", "items.dailyMenuItem", "items.dailyMenuItem.dailyMenu"})
    Optional<Reservation> findWithItemsByIdAndStoreId(Long id, Long storeId);

    /** 사장님 목록용. 품절 표시에 필요한 오늘 메뉴 항목까지 한 번에 읽는다. */
    @EntityGraph(attributePaths = {"items", "items.dailyMenuItem", "items.dailyMenuItem.dailyMenu"})
    List<Reservation> findAllWithItemsByStoreIdAndReservationDate(Long storeId, LocalDate reservationDate);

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

    /** 목록용: 여러 번호의 특정 상태 예약 수를 번호별로 한 번에 센다. 0건인 번호는 결과에 없다. */
    @Query("""
            select r.phone as phone, count(r) as count
            from Reservation r
            where r.store.id = :storeId and r.status = :status and r.phone in :phones
            group by r.phone""")
    List<PhoneCount> countByPhones(@Param("storeId") Long storeId, @Param("status") ReservationStatus status,
                                   @Param("phones") Collection<String> phones);

    /**
     * 이 오늘 메뉴의 항목 중 예약이 하나라도 참조하는 반찬(MenuItem) ID. 상태는 가리지 않는다 —
     * 끝난 예약의 항목도 외래 키로 오늘 메뉴 항목을 붙잡고 있어 지울 수 없기 때문이다.
     */
    @Query("""
            select distinct dmi.menuItem.id
            from ReservationItem ri join ri.dailyMenuItem dmi
            where dmi.dailyMenu.id = :dailyMenuId""")
    List<Long> findReservedMenuItemIds(@Param("dailyMenuId") Long dailyMenuId);

    /** 스케줄러: 처리·재읽기는 {@link #findByIdForUpdate}로 한다. */
    @Query("""
            select r.id from Reservation r
            where r.status = :status and r.delayAlertAt <= :now and r.delayAlertSentAt is null
            order by r.id""")
    List<Long> findIdsForDelayAlert(@Param("status") ReservationStatus status, @Param("now") LocalDateTime now,
                                    Pageable pageable);

    @Query("""
            select r.id from Reservation r
            where r.status = :status and r.expiresAt <= :now
            order by r.id""")
    List<Long> findIdsToExpire(@Param("status") ReservationStatus status, @Param("now") LocalDateTime now,
                               Pageable pageable);

    @Query("""
            select r.id from Reservation r
            where r.status = :status and r.closesAt <= :now
            order by r.id""")
    List<Long> findIdsForNoShow(@Param("status") ReservationStatus status, @Param("now") LocalDateTime now,
                                Pageable pageable);

    /** 스케줄러 처리용. 사장님·손님 처리와 동시에 바꾸지 않도록 행을 잠그고 다시 읽는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reservation r where r.id = :id")
    Optional<Reservation> findByIdForUpdate(@Param("id") Long id);

    /** 개인정보 파기 배치용: 기준일 이전 예약 중 아직 전화번호가 남은 것. 파기하면 조건에서 빠진다. */
    @Query("""
            select r from Reservation r
            where r.reservationDate < :cutoff and r.phone is not null
            order by r.id""")
    List<Reservation> findPurgeTargets(@Param("cutoff") LocalDate cutoff, Pageable pageable);

    interface PhoneCount {
        String getPhone();

        long getCount();
    }
}
