package com.banchan.server.reservation;

import com.banchan.server.notification.NotificationEnqueuer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * 시간 규칙 처리. 예약 하나당 트랜잭션 하나이고, 행을 잠그고 다시 읽어 그새 상태가 바뀌었으면 조용히 건너뛴다.
 * 한 건이 실패해도 그 건만 되돌아간다.
 */
@Service
@RequiredArgsConstructor
public class ReservationRuleService {

    private final ReservationRepository reservationRepository;
    private final NotificationEnqueuer notificationEnqueuer;
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void sendDelayAlert(Long id) {
        LocalDateTime now = LocalDateTime.now(clock);
        reservationRepository.findByIdForUpdate(id)
                .filter(r -> r.getStatus() == ReservationStatus.REQUESTED
                        && r.getDelayAlertSentAt() == null
                        && !r.getDelayAlertAt().isAfter(now))
                .ifPresent(r -> {
                    r.markDelayAlertSent(now);
                    notificationEnqueuer.delayed(r);
                    notificationEnqueuer.ownerDelayReminder(r);
                });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void expire(Long id) {
        LocalDateTime now = LocalDateTime.now(clock);
        reservationRepository.findByIdForUpdate(id)
                .filter(r -> r.getStatus() == ReservationStatus.REQUESTED && !r.getExpiresAt().isAfter(now))
                .ifPresent(r -> {
                    r.expire(now);
                    notificationEnqueuer.expired(r);
                });
    }

    /** 가게 마감까지 안 온 확인된 예약. 손님에게 문자는 보내지 않는다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markNoShow(Long id) {
        LocalDateTime now = LocalDateTime.now(clock);
        reservationRepository.findByIdForUpdate(id)
                .filter(r -> r.getStatus() == ReservationStatus.CONFIRMED && !r.getClosesAt().isAfter(now))
                .ifPresent(r -> r.markNoShow(ActorType.SYSTEM, now));
    }
}
