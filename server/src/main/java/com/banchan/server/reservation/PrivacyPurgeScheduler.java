package com.banchan.server.reservation;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * 매일 새벽 3시, 보관 기간(기본 90일)이 지난 예약의 전화번호·이름과 알림 발송 대기열의 수신자·본문을 지운다.
 * 예약 행·품목·상태 이력·금액은 숫자 집계를 위해 남긴다. 1,000건씩 끊어 각각 별도 트랜잭션으로 처리한다.
 * 로그에는 건수만 남긴다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PrivacyPurgeScheduler {

    static final int BATCH_SIZE = 1_000;

    private final PrivacyPurgeBatch batch;
    private final ReservationProperties properties;
    private final Clock clock;

    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Seoul")
    public void purge() {
        LocalDate cutoff = LocalDate.now(clock).minusDays(properties.phoneRetentionDays());
        int total = 0;
        int purged;
        do {
            purged = batch.purgeBatch(cutoff, BATCH_SIZE);
            total += purged;
        } while (purged == BATCH_SIZE);
        log.info("개인정보 보관 기간 파기 완료 count={}", total);
    }
}
