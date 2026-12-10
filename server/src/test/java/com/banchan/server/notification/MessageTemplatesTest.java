package com.banchan.server.notification;

import com.banchan.server.reservation.ConfirmResult.ItemChange;
import com.banchan.server.reservation.RejectReason;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MessageTemplatesTest {

    private static final String FOOTER = "\n문의는 가게로 연락 주세요 (02-000-0000)";
    private static final LocalDateTime PICKUP_AT = LocalDateTime.of(2026, 12, 10, 18, 0);

    private final MessageTemplates templates = new MessageTemplates();

    @Test
    void receivedContainsLinkAndFooter() {
        String body = templates.received("반찬가게", "02-000-0000", "https://x/r/tok");

        assertThat(body).isEqualTo("[반찬가게] 예약을 받았어요. 가게에서 확인하면 다시 알려 드릴게요."
                + "\n예약 보기·취소: https://x/r/tok" + FOOTER);
    }

    @Test
    void confirmed() {
        assertThat(templates.confirmed("반찬가게", "02-000-0000", PICKUP_AT))
                .isEqualTo("[반찬가게] 예약이 확인됐어요. 오늘 18:00에 찾으러 와 주세요." + FOOTER);
    }

    @Test
    void partialDescribesRemovedAndReduced() {
        String body = templates.partiallyConfirmed("반찬가게", "02-000-0000", PICKUP_AT,
                List.of(new ItemChange("멸치볶음", 1, 0), new ItemChange("잡채", 2, 1)));

        assertThat(body).isEqualTo("[반찬가게] 예약이 일부만 확인됐어요. 멸치볶음 품절로 빠졌어요, 잡채 2개 → 1개"
                + "\n오늘 18:00에 찾으러 와 주세요. 원하지 않으시면 처음 받은 문자의 링크로 취소해 주세요." + FOOTER);
    }

    @Test
    void rejectedShowsReasonLabel() {
        assertThat(templates.rejected("반찬가게", "02-000-0000", RejectReason.SOLD_OUT))
                .isEqualTo("[반찬가게] 죄송해요, 예약을 받지 못했어요. (품절)" + FOOTER);
    }

    @Test
    void delayed() {
        assertThat(templates.delayed("반찬가게", "02-000-0000"))
                .isEqualTo("[반찬가게] 가게가 바빠 확인이 늦어지고 있어요. 조금만 기다려 주세요." + FOOTER);
    }

    @Test
    void expired() {
        assertThat(templates.expired("반찬가게", "02-000-0000"))
                .isEqualTo("[반찬가게] 가게에서 확인하지 못해 예약이 취소됐어요. 죄송해요." + FOOTER);
    }

    @Test
    void ownerNewReservationBody() {
        MessageTemplates.Push push = templates.ownerNewReservation("김OO", PICKUP_AT, 3);

        assertThat(push.title()).isEqualTo("새 예약");
        assertThat(push.body()).isEqualTo("김OO · 18:00 픽업 · 반찬 3가지");
    }

    @Test
    void ownerDelayReminder() {
        MessageTemplates.Push push = templates.ownerDelayReminder("김OO", PICKUP_AT);

        assertThat(push.title()).isEqualTo("확인을 기다리는 예약");
        assertThat(push.body()).isEqualTo("김OO · 18:00 픽업");
    }

    @Test
    void ownerConfirmedCancelled() {
        MessageTemplates.Push push = templates.ownerConfirmedCancelled("김OO", PICKUP_AT);

        assertThat(push.title()).isEqualTo("확인한 예약이 취소됐어요");
        assertThat(push.body()).isEqualTo("김OO · 18:00 픽업. 빼 둔 반찬을 다시 파셔도 돼요.");
    }
}
