package com.banchan.server.notification;

import com.banchan.server.reservation.ConfirmResult.ItemChange;
import com.banchan.server.reservation.RejectReason;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

/** 손님 문자와 사장님 푸시 문구. */
@Component
public class MessageTemplates {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    public record Push(String title, String body) {
    }

    public String received(String storeName, String storePhone, String link) {
        return withFooter("[" + storeName + "] 예약을 받았어요. 가게에서 확인하면 다시 알려 드릴게요."
                + "\n예약 보기·취소: " + link, storePhone);
    }

    public String confirmed(String storeName, String storePhone, LocalDateTime pickupAt) {
        return withFooter("[" + storeName + "] 예약이 확인됐어요. 오늘 " + time(pickupAt) + "에 찾으러 와 주세요.", storePhone);
    }

    public String partiallyConfirmed(String storeName, String storePhone, LocalDateTime pickupAt,
                                     List<ItemChange> changes) {
        String described = changes.stream().map(MessageTemplates::describe).collect(Collectors.joining(", "));
        return withFooter("[" + storeName + "] 예약이 일부만 확인됐어요. " + described
                + "\n오늘 " + time(pickupAt) + "에 찾으러 와 주세요. 원하지 않으시면 처음 받은 문자의 링크로 취소해 주세요.",
                storePhone);
    }

    public String rejected(String storeName, String storePhone, RejectReason reason) {
        return withFooter("[" + storeName + "] 죄송해요, 예약을 받지 못했어요. (" + reason.getLabel() + ")", storePhone);
    }

    public String delayed(String storeName, String storePhone) {
        return withFooter("[" + storeName + "] 가게가 바빠 확인이 늦어지고 있어요. 조금만 기다려 주세요.", storePhone);
    }

    public String expired(String storeName, String storePhone) {
        return withFooter("[" + storeName + "] 가게에서 확인하지 못해 예약이 취소됐어요. 죄송해요.", storePhone);
    }

    public Push ownerNewReservation(String customerName, LocalDateTime pickupAt, int itemCount) {
        return new Push("새 예약", customerName + " · " + time(pickupAt) + " 픽업 · 반찬 " + itemCount + "가지");
    }

    public Push ownerDelayReminder(String customerName, LocalDateTime pickupAt) {
        return new Push("확인을 기다리는 예약", customerName + " · " + time(pickupAt) + " 픽업");
    }

    public Push ownerConfirmedCancelled(String customerName, LocalDateTime pickupAt) {
        return new Push("확인한 예약이 취소됐어요",
                customerName + " · " + time(pickupAt) + " 픽업. 빼 둔 반찬을 다시 파셔도 돼요.");
    }

    private static String describe(ItemChange change) {
        if (change.confirmed() == 0) {
            return change.menuName() + " 품절로 빠졌어요";
        }
        return change.menuName() + " " + change.requested() + "개 → " + change.confirmed() + "개";
    }

    private static String withFooter(String message, String storePhone) {
        return message + "\n문의는 가게로 연락 주세요 (" + storePhone + ")";
    }

    private static String time(LocalDateTime pickupAt) {
        return pickupAt.format(HH_MM);
    }
}
