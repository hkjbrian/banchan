package com.banchan.server.reservation;

import com.banchan.server.common.BaseTimeEntity;
import com.banchan.server.common.BusinessException;
import com.banchan.server.common.PhoneNumber;
import com.banchan.server.reservation.ConfirmResult.ItemChange;
import com.banchan.server.store.Store;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Getter
@Entity
@Table(name = "reservation")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Reservation extends BaseTimeEntity {

    static final int MAX_NAME_LENGTH = 20;
    static final int MAX_ITEMS = 20;
    static final String ERASED_NAME = "(삭제됨)";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Column(name = "reservation_date", nullable = false)
    private LocalDate reservationDate;

    @Column(name = "pickup_at", nullable = false)
    private LocalDateTime pickupAt;

    @Column(name = "customer_name", nullable = false, length = MAX_NAME_LENGTH)
    private String customerName;

    /** 숫자만 남긴 휴대폰 번호. 보관 기간이 지나 파기하면 null. */
    @Column(length = 11)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReservationStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "reject_reason", length = 20)
    private RejectReason rejectReason;

    /** 손님 링크용 비밀 토큰의 SHA-256. 원문은 저장하지 않는다. */
    @Column(name = "access_token_hash", nullable = false, unique = true, length = 64)
    private String accessTokenHash;

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    /** 이때까지 확인이 없으면 확인 지연 안내를 보낸다. */
    @Column(name = "delay_alert_at", nullable = false)
    private LocalDateTime delayAlertAt;

    @Column(name = "delay_alert_sent_at")
    private LocalDateTime delayAlertSentAt;

    /** 이때까지 확인이 없으면 자동 만료. */
    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    /** 가게 마감 시각. 이때까지 "확인됨"이면 안 옴 처리. */
    @Column(name = "closes_at", nullable = false)
    private LocalDateTime closesAt;

    @Column(name = "privacy_consented_at", nullable = false)
    private LocalDateTime privacyConsentedAt;

    @OrderBy("id")
    @OneToMany(mappedBy = "reservation", cascade = CascadeType.ALL)
    private List<ReservationItem> items = new ArrayList<>();

    @OrderBy("id")
    @OneToMany(mappedBy = "reservation", cascade = CascadeType.PERSIST)
    private List<ReservationStatusHistory> histories = new ArrayList<>();

    /**
     * 손님 예약 접수. 개인정보 수집 동의는 호출 전에 받았다고 보고 {@code now}를 동의 시각으로 남긴다.
     * {@code expiresAt}·{@code delayAlertAt}은 {@link PickupSlotPolicy}로 계산해 넘긴다.
     */
    public static Reservation request(Store store, LocalDate reservationDate, LocalDateTime pickupAt,
                                      String customerName, String normalizedPhone, List<ReservationItem> items,
                                      String accessTokenHash, LocalDateTime now,
                                      LocalDateTime expiresAt, LocalDateTime delayAlertAt) {
        if (store == null || reservationDate == null || pickupAt == null || now == null
                || expiresAt == null || delayAlertAt == null) {
            throw new IllegalArgumentException("예약에 필요한 값이 비었어요");
        }
        if (!pickupAt.toLocalDate().equals(reservationDate)) {
            throw new IllegalArgumentException("찾으러 갈 시각은 예약 날짜여야 해요");
        }
        if (customerName == null || customerName.isBlank() || customerName.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("이름은 1~20자여야 해요");
        }
        if (items == null || items.isEmpty() || items.size() > MAX_ITEMS) {
            throw new IllegalArgumentException("반찬은 1~20가지여야 해요");
        }
        Set<Object> distinctMenuItems = Collections.newSetFromMap(new IdentityHashMap<>());
        items.forEach(item -> distinctMenuItems.add(item.getDailyMenuItem()));
        if (distinctMenuItems.size() != items.size()) {
            throw new IllegalArgumentException("같은 반찬을 두 번 담을 수 없어요");
        }
        if (accessTokenHash == null || accessTokenHash.isBlank()) {
            throw new IllegalArgumentException("접근 토큰이 필요해요");
        }

        Reservation reservation = new Reservation();
        reservation.store = store;
        reservation.reservationDate = reservationDate;
        reservation.pickupAt = pickupAt;
        reservation.customerName = customerName;
        reservation.phone = PhoneNumber.normalize(normalizedPhone);
        reservation.status = ReservationStatus.REQUESTED;
        reservation.accessTokenHash = accessTokenHash;
        reservation.requestedAt = now;
        reservation.privacyConsentedAt = now;
        reservation.delayAlertAt = delayAlertAt;
        reservation.expiresAt = expiresAt;
        reservation.closesAt = store.closingAt(reservationDate);
        items.forEach(item -> {
            item.attachTo(reservation);
            reservation.items.add(item);
        });
        reservation.histories.add(new ReservationStatusHistory(
                reservation, null, ReservationStatus.REQUESTED, ActorType.CUSTOMER, null, now));
        return reservation;
    }

    /**
     * 사장님 확인(전부 또는 일부). 키는 {@link ReservationItem} ID, 값은 확인 수량(0이면 뺌).
     * 모든 항목의 값이 있어야 하고 0 이상 요청 수량 이하여야 한다. 전부 0이면 확인할 수 없다(거절해야 함).
     */
    public ConfirmResult confirm(Map<Long, Integer> confirmedQuantityByItemId, LocalDateTime now) {
        requireAwaitingConfirmation(now);
        validateConfirmedQuantities(confirmedQuantityByItemId);

        List<ItemChange> changes = new ArrayList<>();
        for (ReservationItem item : items) {
            int confirmed = confirmedQuantityByItemId.get(item.getId());
            item.confirmQuantity(confirmed);
            if (item.isReduced()) {
                changes.add(new ItemChange(item.getMenuName(), item.getRequestedQuantity(), confirmed));
            }
        }
        this.confirmedAt = now;
        changeStatus(ReservationStatus.CONFIRMED, ActorType.OWNER, describe(changes), now);
        return new ConfirmResult(!changes.isEmpty(), changes);
    }

    /** 바꾸기 전에 전부 검사해, 실패하면 아무 항목도 바뀌지 않게 한다. */
    private void validateConfirmedQuantities(Map<Long, Integer> confirmedQuantityByItemId) {
        if (confirmedQuantityByItemId == null || confirmedQuantityByItemId.size() != items.size()) {
            throw new BusinessException(ReservationErrorCode.INVALID_CONFIRMED_QUANTITY);
        }
        boolean allRemoved = true;
        for (ReservationItem item : items) {
            Integer confirmed = confirmedQuantityByItemId.get(item.getId());
            if (confirmed == null || confirmed < 0 || confirmed > item.getRequestedQuantity()) {
                throw new BusinessException(ReservationErrorCode.INVALID_CONFIRMED_QUANTITY);
            }
            allRemoved &= confirmed == 0;
        }
        if (allRemoved) {
            throw new BusinessException(ReservationErrorCode.ALL_ITEMS_REMOVED);
        }
    }

    /** 이력 메모: "잡채 2→1, 멸치볶음 1→0". 바뀐 항목이 없으면 null. */
    private static String describe(List<ItemChange> changes) {
        if (changes.isEmpty()) {
            return null;
        }
        return changes.stream()
                .map(c -> c.menuName() + " " + c.requested() + "→" + c.confirmed())
                .collect(Collectors.joining(", "));
    }

    public void reject(RejectReason reason, LocalDateTime now) {
        if (reason == null) {
            throw new IllegalArgumentException("거절 사유가 필요해요");
        }
        requireAwaitingConfirmation(now);
        this.rejectReason = reason;
        changeStatus(ReservationStatus.REJECTED, ActorType.OWNER, reason.getLabel(), now);
    }

    /** 접수됨·확인됨 예약을 찾으러 갈 시각 전까지만 취소할 수 있다. */
    /** 손님이 지금 취소할 수 있는가: 진행 중 상태이고 픽업 시각 전. */
    public boolean isCancellableAt(LocalDateTime now) {
        return status.isActive() && now.isBefore(pickupAt);
    }

    public void cancelByCustomer(LocalDateTime now) {
        if (!status.isActive()) {
            throw new BusinessException(ReservationErrorCode.INVALID_STATUS_TRANSITION);
        }
        if (!isCancellableAt(now)) {
            throw new BusinessException(ReservationErrorCode.CANCEL_TOO_LATE);
        }
        changeStatus(ReservationStatus.CANCELLED, ActorType.CUSTOMER, null, now);
    }

    public void markPickedUp(LocalDateTime now) {
        requireStatus(ReservationStatus.CONFIRMED);
        changeStatus(ReservationStatus.PICKED_UP, ActorType.OWNER, null, now);
    }

    public void expire(LocalDateTime now) {
        requireStatus(ReservationStatus.REQUESTED);
        changeStatus(ReservationStatus.EXPIRED, ActorType.SYSTEM, null, now);
    }

    /** 사장님 수동 처리는 OWNER, 마감 자동 처리는 SYSTEM. */
    public void markNoShow(ActorType actor, LocalDateTime now) {
        if (actor != ActorType.OWNER && actor != ActorType.SYSTEM) {
            throw new IllegalArgumentException("안 옴 처리는 사장님이나 시스템만 할 수 있어요");
        }
        requireStatus(ReservationStatus.CONFIRMED);
        changeStatus(ReservationStatus.NO_SHOW, actor, null, now);
    }

    /** 확인 지연 안내를 보냈음을 남긴다. 상태 변경이 아니므로 이력은 남기지 않는다. */
    public void markDelayAlertSent(LocalDateTime now) {
        requireStatus(ReservationStatus.REQUESTED);
        this.delayAlertSentAt = now;
    }

    public long totalPrice() {
        return items.stream().mapToLong(ReservationItem::subtotal).sum();
    }

    /** 보관 기간이 지난 예약의 개인정보 파기. 상태·금액·이력은 집계를 위해 남긴다. */
    public void erasePersonalInfo() {
        this.phone = null;
        this.customerName = ERASED_NAME;
    }

    public List<ReservationItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    public List<ReservationStatusHistory> getHistories() {
        return Collections.unmodifiableList(histories);
    }

    /**
     * 사장님이 확인·거절할 수 있는 상태인지. 만료 시각이 지났으면 스케줄러가 아직 만료 처리하지 않았더라도
     * 처리할 수 없다(곧 만료 문자가 나간다).
     */
    private void requireAwaitingConfirmation(LocalDateTime now) {
        requireStatus(ReservationStatus.REQUESTED);
        if (!now.isBefore(expiresAt)) {
            throw new BusinessException(ReservationErrorCode.INVALID_STATUS_TRANSITION);
        }
    }

    private void requireStatus(ReservationStatus expected) {
        if (status != expected) {
            throw new BusinessException(ReservationErrorCode.INVALID_STATUS_TRANSITION);
        }
    }

    private void changeStatus(ReservationStatus to, ActorType actor, String memo, LocalDateTime now) {
        histories.add(new ReservationStatusHistory(this, status, to, actor, memo, now));
        this.status = to;
    }
}
