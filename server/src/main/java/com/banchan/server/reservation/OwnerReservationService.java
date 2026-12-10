package com.banchan.server.reservation;

import com.banchan.server.common.BusinessException;
import com.banchan.server.menu.DailyMenu;
import com.banchan.server.menu.DailyMenuItem;
import com.banchan.server.menu.DailyMenuRepository;
import com.banchan.server.notification.NotificationEnqueuer;
import com.banchan.server.reservation.dto.ConfirmReservationRequest;
import com.banchan.server.reservation.dto.OwnerReservationDetail;
import com.banchan.server.reservation.dto.OwnerReservationSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** 사장님 예약 처리. 모든 조회·변경은 이 가게 예약으로 한정하고, 없으면 404로 답한다. */
@Service
@RequiredArgsConstructor
@Transactional
public class OwnerReservationService {

    /** 접수됨(접수 오래된 순) → 확인됨(픽업 이른 순) → 나머지(최근 변경 순). */
    private static final Comparator<Reservation> LIST_ORDER = OwnerReservationService::compareForList;

    private final ReservationRepository reservationRepository;
    private final DailyMenuRepository dailyMenuRepository;
    private final NotificationEnqueuer notificationEnqueuer;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<OwnerReservationSummary> list(Long storeId, LocalDate date) {
        LocalDate day = date != null ? date : LocalDate.now(clock);
        List<Reservation> reservations =
                reservationRepository.findAllWithItemsByStoreIdAndReservationDate(storeId, day);
        Map<String, Long> noShowCounts = noShowCountsByPhone(storeId, reservations);
        return reservations.stream()
                .sorted(LIST_ORDER)
                .map(r -> OwnerReservationSummary.of(r,
                        r.getPhone() == null ? 0 : noShowCounts.getOrDefault(r.getPhone(), 0L)))
                .toList();
    }

    @Transactional(readOnly = true)
    public OwnerReservationDetail get(Long storeId, Long id) {
        Reservation reservation = reservationRepository.findWithItemsByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new BusinessException(ReservationErrorCode.RESERVATION_NOT_FOUND));
        return detail(storeId, reservation);
    }

    /**
     * 예약을 잠그고 확인한 뒤, 함께 고른 오늘 메뉴 항목을 품절로 바꾸고 확인 문자를 저장한다.
     * 품절 항목이 이 가게 오늘 메뉴가 아니면 400이고 확인까지 모두 되돌린다.
     */
    public OwnerReservationDetail confirm(Long storeId, Long id, ConfirmReservationRequest request) {
        Reservation reservation = findLocked(storeId, id);
        LocalDateTime now = LocalDateTime.now(clock);

        ConfirmResult result = reservation.confirm(request.confirmedQuantityByItemId(), now);
        todayMenuItems(storeId, now.toLocalDate(), request.soldOutDailyMenuItemIds())
                .forEach(DailyMenuItem::markSoldOut);
        notificationEnqueuer.confirmed(reservation, result);
        return detail(storeId, reservation);
    }

    public OwnerReservationDetail reject(Long storeId, Long id, RejectReason reason) {
        Reservation reservation = findLocked(storeId, id);
        reservation.reject(reason, LocalDateTime.now(clock));
        notificationEnqueuer.rejected(reservation);
        return detail(storeId, reservation);
    }

    public OwnerReservationDetail markPickedUp(Long storeId, Long id) {
        Reservation reservation = findLocked(storeId, id);
        reservation.markPickedUp(LocalDateTime.now(clock));
        return detail(storeId, reservation);
    }

    public OwnerReservationDetail markNoShow(Long storeId, Long id) {
        Reservation reservation = findLocked(storeId, id);
        reservation.markNoShow(ActorType.OWNER, LocalDateTime.now(clock));
        return detail(storeId, reservation);
    }

    private Reservation findLocked(Long storeId, Long id) {
        return reservationRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new BusinessException(ReservationErrorCode.RESERVATION_NOT_FOUND));
    }

    /** 이 가게 오늘 메뉴의 항목만 돌려준다. 하나라도 아니면 ITEM_NOT_AVAILABLE. */
    private List<DailyMenuItem> todayMenuItems(Long storeId, LocalDate today, List<Long> dailyMenuItemIds) {
        if (dailyMenuItemIds.isEmpty()) {
            return List.of();
        }
        DailyMenu menu = dailyMenuRepository.findByStoreIdAndMenuDate(storeId, today)
                .orElseThrow(() -> new BusinessException(ReservationErrorCode.ITEM_NOT_AVAILABLE));
        return dailyMenuItemIds.stream()
                .map(itemId -> menu.findItem(itemId)
                        .orElseThrow(() -> new BusinessException(ReservationErrorCode.ITEM_NOT_AVAILABLE)))
                .toList();
    }

    private OwnerReservationDetail detail(Long storeId, Reservation reservation) {
        long noShowCount = reservation.getPhone() == null ? 0
                : reservationRepository.countByStoreIdAndPhoneAndStatus(
                        storeId, reservation.getPhone(), ReservationStatus.NO_SHOW);
        return OwnerReservationDetail.of(reservation, noShowCount);
    }

    private Map<String, Long> noShowCountsByPhone(Long storeId, List<Reservation> reservations) {
        List<String> phones = reservations.stream().map(Reservation::getPhone)
                .filter(Objects::nonNull).distinct().toList();
        if (phones.isEmpty()) {
            return Map.of();
        }
        return reservationRepository.countByPhones(storeId, ReservationStatus.NO_SHOW, phones).stream()
                .collect(Collectors.toMap(ReservationRepository.PhoneCount::getPhone,
                        ReservationRepository.PhoneCount::getCount));
    }

    private static int compareForList(Reservation a, Reservation b) {
        int byGroup = Integer.compare(listGroup(a.getStatus()), listGroup(b.getStatus()));
        if (byGroup != 0) {
            return byGroup;
        }
        int byTime = switch (a.getStatus()) {
            case REQUESTED -> a.getRequestedAt().compareTo(b.getRequestedAt());
            case CONFIRMED -> a.getPickupAt().compareTo(b.getPickupAt());
            default -> b.getUpdatedAt().compareTo(a.getUpdatedAt());
        };
        return byTime != 0 ? byTime : a.getId().compareTo(b.getId());
    }

    private static int listGroup(ReservationStatus status) {
        return switch (status) {
            case REQUESTED -> 0;
            case CONFIRMED -> 1;
            default -> 2;
        };
    }
}
