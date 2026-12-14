package com.banchan.server.reservation;

import com.banchan.server.common.BusinessException;
import com.banchan.server.common.PhoneNumber;
import com.banchan.server.menu.DailyMenu;
import com.banchan.server.menu.DailyMenuItem;
import com.banchan.server.menu.DailyMenuRepository;
import com.banchan.server.notification.NotificationEnqueuer;
import com.banchan.server.reservation.dto.CreateReservationRequest;
import com.banchan.server.reservation.dto.CreateReservationResponse;
import com.banchan.server.reservation.dto.ReservationView;
import com.banchan.server.reservation.dto.TodayMenuResponse;
import com.banchan.server.store.Store;
import com.banchan.server.store.StoreErrorCode;
import com.banchan.server.store.StoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class CustomerReservationService {

    private static final EnumSet<ReservationStatus> ACTIVE_STATUSES =
            EnumSet.of(ReservationStatus.REQUESTED, ReservationStatus.CONFIRMED);

    private final StoreRepository storeRepository;
    private final DailyMenuRepository dailyMenuRepository;
    private final ReservationRepository reservationRepository;
    private final PickupSlotPolicy pickupSlotPolicy;
    private final ReservationProperties properties;
    private final NotificationEnqueuer notificationEnqueuer;
    private final Clock clock;

    @Transactional(readOnly = true)
    public TodayMenuResponse getToday(String slug) {
        Store store = storeRepository.findBySlug(slug)
                .orElseThrow(() -> new BusinessException(StoreErrorCode.STORE_NOT_FOUND));
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();

        if (!store.isOpenOn(today)) {
            return TodayMenuResponse.empty(store, false);
        }
        Optional<DailyMenu> menu = dailyMenuRepository.findByStoreIdAndMenuDate(store.getId(), today)
                .filter(DailyMenu::isPublished);
        if (menu.isEmpty()) {
            return TodayMenuResponse.empty(store, true);
        }
        return TodayMenuResponse.published(store, menu.get().getItems(), pickupSlotPolicy.availableSlots(store, now));
    }

    /**
     * 같은 번호의 진행 중 예약 수를 세기 전에 가게 행을 잠가, 같은 번호로 동시에 들어온 요청이
     * 둘 다 제한을 통과하는 일을 막는다. 잠금은 이 트랜잭션이 끝날 때 풀린다.
     */
    @Transactional
    public CreateReservationResponse create(String slug, CreateReservationRequest request) {
        String phone = PhoneNumber.normalize(request.phone());
        if (!Boolean.TRUE.equals(request.privacyConsent())) {
            throw new BusinessException(ReservationErrorCode.PRIVACY_CONSENT_REQUIRED);
        }
        Store store = storeRepository.findLockedBySlug(slug)
                .orElseThrow(() -> new BusinessException(StoreErrorCode.STORE_NOT_FOUND));
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();

        if (!store.isOpenOn(today)) {
            throw new BusinessException(ReservationErrorCode.STORE_CLOSED_TODAY);
        }
        DailyMenu menu = dailyMenuRepository.findByStoreIdAndMenuDate(store.getId(), today)
                .filter(DailyMenu::isPublished)
                .orElseThrow(() -> new BusinessException(ReservationErrorCode.DAILY_MENU_NOT_PUBLISHED));

        List<ReservationItem> items = new ArrayList<>();
        for (CreateReservationRequest.Line line : request.items()) {
            DailyMenuItem menuItem = menu.findItem(line.dailyMenuItemId())
                    .filter(DailyMenuItem::isAvailable)
                    .orElseThrow(() -> new BusinessException(ReservationErrorCode.ITEM_NOT_AVAILABLE));
            items.add(ReservationItem.of(menuItem, line.quantity()));
        }

        LocalTime pickupTime = LocalTime.parse(request.pickupTime());
        pickupSlotPolicy.validate(store, now, pickupTime);

        long active = reservationRepository.countByStoreIdAndPhoneAndStatusIn(store.getId(), phone, ACTIVE_STATUSES);
        if (active >= properties.maxActivePerPhone()) {
            throw new BusinessException(ReservationErrorCode.TOO_MANY_ACTIVE_RESERVATIONS);
        }

        String accessToken = AccessTokens.generate();
        LocalDateTime pickupAt = today.atTime(pickupTime);
        Reservation reservation = reservationRepository.save(Reservation.request(
                store, today, pickupAt, request.customerName().strip(), phone, items,
                AccessTokens.hash(accessToken), now,
                pickupSlotPolicy.expiresAt(now, pickupAt), pickupSlotPolicy.delayAlertAt(now)));

        notificationEnqueuer.received(reservation, accessToken);
        notificationEnqueuer.ownerNewReservation(reservation);
        return CreateReservationResponse.of(reservation, accessToken);
    }

    @Transactional(readOnly = true)
    public ReservationView get(String token) {
        Reservation reservation = reservationRepository.findWithItemsByAccessTokenHash(AccessTokens.hash(token))
                .orElseThrow(() -> new BusinessException(ReservationErrorCode.RESERVATION_NOT_FOUND));
        return ReservationView.of(reservation, LocalDateTime.now(clock));
    }

    @Transactional
    public ReservationView cancel(String token) {
        Reservation reservation = reservationRepository.findByAccessTokenHash(AccessTokens.hash(token))
                .orElseThrow(() -> new BusinessException(ReservationErrorCode.RESERVATION_NOT_FOUND));
        LocalDateTime now = LocalDateTime.now(clock);
        boolean wasConfirmed = reservation.getStatus() == ReservationStatus.CONFIRMED;

        reservation.cancelByCustomer(now);

        if (wasConfirmed) {
            notificationEnqueuer.ownerConfirmedCancelled(reservation);
        }
        return ReservationView.of(reservation, now);
    }
}
