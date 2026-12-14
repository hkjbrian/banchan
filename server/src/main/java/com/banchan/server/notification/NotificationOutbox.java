package com.banchan.server.notification;

import com.banchan.server.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 보낼 알림 한 통. 발송은 별도 발송기가 PENDING 행을 읽어 처리한다. */
@Getter
@Entity
@Table(name = "notification_outbox")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationOutbox extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NotificationType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NotificationChannel channel;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(name = "reservation_id", nullable = false)
    private Long reservationId;

    /** SMS면 전화번호, 사장님 푸시면 storeId 문자열. */
    @Column(nullable = false, length = 20)
    private String recipient;

    /** 푸시만 사용한다. */
    @Column(length = 100)
    private String title;

    @Column(nullable = false, length = 1000)
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NotificationStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private LocalDateTime nextAttemptAt;

    @Column(name = "dedup_key", nullable = false, length = 80, unique = true)
    private String dedupKey;

    public static NotificationOutbox create(NotificationType type, NotificationChannel channel, Long storeId,
                                            Long reservationId, String recipient, String title, String body,
                                            LocalDateTime now) {
        NotificationOutbox outbox = new NotificationOutbox();
        outbox.type = type;
        outbox.channel = channel;
        outbox.storeId = storeId;
        outbox.reservationId = reservationId;
        outbox.recipient = recipient;
        outbox.title = title;
        outbox.body = body;
        outbox.status = NotificationStatus.PENDING;
        outbox.attempts = 0;
        outbox.nextAttemptAt = now;
        outbox.dedupKey = dedupKey(type, reservationId);
        return outbox;
    }

    public static String dedupKey(NotificationType type, Long reservationId) {
        return type.name() + ":" + reservationId;
    }
}
