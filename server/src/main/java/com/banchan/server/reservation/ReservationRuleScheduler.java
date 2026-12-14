package com.banchan.server.reservation;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Consumer;

/**
 * 1분마다 만료 → 확인 지연 안내 → 안 옴 순으로 처리한다. 만료를 먼저 해 같은 예약에 만료·지연 문자가 함께 나가지 않게 한다.
 * 규칙마다 한 번에 100건까지만 처리하고 남은 건 다음 실행이 맡는다(계속 실패하는 건 때문에 무한히 돌지 않도록).
 * 서버가 한 대라 중복 실행 방지는 없다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReservationRuleScheduler {

    static final int BATCH_SIZE = 100;

    private final ReservationRepository reservationRepository;
    private final ReservationRuleService ruleService;
    private final Clock clock;

    @Scheduled(fixedDelay = 60_000)
    public void runOnce() {
        LocalDateTime now = LocalDateTime.now(clock);
        PageRequest page = PageRequest.of(0, BATCH_SIZE);
        process("expire", reservationRepository.findIdsToExpire(ReservationStatus.REQUESTED, now, page),
                ruleService::expire);
        process("delayAlert", reservationRepository.findIdsForDelayAlert(ReservationStatus.REQUESTED, now, page),
                ruleService::sendDelayAlert);
        process("noShow", reservationRepository.findIdsForNoShow(ReservationStatus.CONFIRMED, now, page),
                ruleService::markNoShow);
    }

    private void process(String rule, List<Long> ids, Consumer<Long> action) {
        for (Long id : ids) {
            try {
                action.accept(id);
            } catch (Exception e) {
                // 개인정보가 로그에 남지 않도록 예약 ID와 예외 종류만 적는다.
                log.error("예약 시간 규칙 처리 실패 rule={} reservationId={} error={}", rule, id, e.getClass().getSimpleName());
            }
        }
    }
}
