package com.banchan.server.reservation;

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
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** 예약 상태 변경 한 건. {@link Reservation}만 만든다. */
@Getter
@Entity
@Table(name = "reservation_status_history")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReservationStatusHistory {

    static final int MAX_MEMO_LENGTH = 1000; // 20줄 × "반찬이름(30자) 20→19, "가 들어가는 길이

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reservation_id", nullable = false)
    private Reservation reservation;

    /** 접수 이력은 null. */
    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 20)
    private ReservationStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 20)
    private ReservationStatus toStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ActorType actor;

    @Column(length = MAX_MEMO_LENGTH)
    private String memo;

    @Column(name = "changed_at", nullable = false)
    private LocalDateTime changedAt;

    ReservationStatusHistory(Reservation reservation, ReservationStatus fromStatus, ReservationStatus toStatus,
                             ActorType actor, String memo, LocalDateTime changedAt) {
        this.reservation = reservation;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.actor = actor;
        this.memo = memo;
        this.changedAt = changedAt;
    }
}
