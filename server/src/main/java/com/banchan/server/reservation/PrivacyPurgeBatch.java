package com.banchan.server.reservation;

import com.banchan.server.notification.NotificationOutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/** 파기 한 묶음을 한 트랜잭션으로 처리한다. 스케줄러와 분리해 두어 트랜잭션 프록시가 적용되게 한다. */
@Component
@RequiredArgsConstructor
class PrivacyPurgeBatch {

    static final String ERASED = "(삭제됨)";

    private final ReservationRepository reservationRepository;
    private final NotificationOutboxRepository outboxRepository;

    /** @return 이번에 파기한 예약 수 */
    @Transactional
    public int purgeBatch(LocalDate cutoff, int size) {
        List<Reservation> targets = reservationRepository.findPurgeTargets(cutoff, PageRequest.of(0, size));
        if (targets.isEmpty()) {
            return 0;
        }
        targets.forEach(Reservation::erasePersonalInfo);
        outboxRepository.eraseByReservationIds(targets.stream().map(Reservation::getId).toList(), ERASED);
        return targets.size();
    }
}
