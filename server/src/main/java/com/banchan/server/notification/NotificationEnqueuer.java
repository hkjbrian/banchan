package com.banchan.server.notification;

import com.banchan.server.reservation.ConfirmResult;
import com.banchan.server.reservation.Reservation;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/** 보낼 알림을 호출한 쪽 트랜잭션 안에서 outbox에 저장한다. 발송은 별도 발송기가 한다. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class NotificationEnqueuer {

    private final NotificationOutboxRepository repository;
    private final MessageTemplates templates;
    private final Clock clock;

    @Value("${app.base-url}")
    private String baseUrl;

    public void received(Reservation reservation, String accessToken) {
        String link = baseUrl + "/r/" + accessToken;
        enqueueSms(NotificationType.CUSTOMER_RECEIVED, reservation,
                templates.received(storeName(reservation), storePhone(reservation), link));
    }

    public void confirmed(Reservation reservation, ConfirmResult result) {
        // 확인 두 번 → 문자 한 통: 종류가 달라도(전체/일부) 이미 하나 있으면 만들지 않는다.
        if (exists(NotificationType.CUSTOMER_CONFIRMED, reservation)
                || exists(NotificationType.CUSTOMER_PARTIALLY_CONFIRMED, reservation)) {
            return;
        }
        if (result.partial()) {
            enqueueSms(NotificationType.CUSTOMER_PARTIALLY_CONFIRMED, reservation,
                    templates.partiallyConfirmed(storeName(reservation), storePhone(reservation),
                            reservation.getPickupAt(), result.changes()));
        } else {
            enqueueSms(NotificationType.CUSTOMER_CONFIRMED, reservation,
                    templates.confirmed(storeName(reservation), storePhone(reservation), reservation.getPickupAt()));
        }
    }

    public void rejected(Reservation reservation) {
        enqueueSms(NotificationType.CUSTOMER_REJECTED, reservation,
                templates.rejected(storeName(reservation), storePhone(reservation), reservation.getRejectReason()));
    }

    public void delayed(Reservation reservation) {
        enqueueSms(NotificationType.CUSTOMER_DELAYED, reservation,
                templates.delayed(storeName(reservation), storePhone(reservation)));
    }

    public void expired(Reservation reservation) {
        enqueueSms(NotificationType.CUSTOMER_EXPIRED, reservation,
                templates.expired(storeName(reservation), storePhone(reservation)));
    }

    public void ownerNewReservation(Reservation reservation) {
        enqueuePush(NotificationType.OWNER_NEW_RESERVATION, reservation,
                templates.ownerNewReservation(reservation.getCustomerName(), reservation.getPickupAt(),
                        reservation.getItems().size()));
    }

    public void ownerDelayReminder(Reservation reservation) {
        enqueuePush(NotificationType.OWNER_DELAY_REMINDER, reservation,
                templates.ownerDelayReminder(reservation.getCustomerName(), reservation.getPickupAt()));
    }

    public void ownerConfirmedCancelled(Reservation reservation) {
        enqueuePush(NotificationType.OWNER_CONFIRMED_CANCELLED, reservation,
                templates.ownerConfirmedCancelled(reservation.getCustomerName(), reservation.getPickupAt()));
    }

    private void enqueueSms(NotificationType type, Reservation reservation, String body) {
        if (reservation.getPhone() == null) {
            return; // 개인정보 파기 후에는 보낼 곳이 없다
        }
        save(type, NotificationChannel.SMS, reservation, reservation.getPhone(), null, body);
    }

    private void enqueuePush(NotificationType type, Reservation reservation, MessageTemplates.Push push) {
        save(type, NotificationChannel.OWNER_PUSH, reservation,
                String.valueOf(reservation.getStore().getId()), push.title(), push.body());
    }

    private void save(NotificationType type, NotificationChannel channel, Reservation reservation,
                      String recipient, String title, String body) {
        if (exists(type, reservation)) {
            return;
        }
        repository.save(NotificationOutbox.create(type, channel, reservation.getStore().getId(),
                reservation.getId(), recipient, title, body, LocalDateTime.now(clock)));
    }

    private boolean exists(NotificationType type, Reservation reservation) {
        return repository.existsByDedupKey(NotificationOutbox.dedupKey(type, reservation.getId()));
    }

    private static String storeName(Reservation reservation) {
        return reservation.getStore().getName();
    }

    private static String storePhone(Reservation reservation) {
        return reservation.getStore().getPhone();
    }
}
