package com.banchan.server.notification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, Long> {

    boolean existsByDedupKey(String dedupKey);

    /** 개인정보 파기용. 받는 사람·본문(·제목이 있으면 제목)을 지운다. 행 자체는 발송 이력으로 남긴다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update NotificationOutbox o
            set o.recipient = :erased, o.body = :erased,
                o.title = case when o.title is null then null else :erased end
            where o.reservationId in :reservationIds""")
    int eraseByReservationIds(@Param("reservationIds") Collection<Long> reservationIds,
                              @Param("erased") String erased);
}
