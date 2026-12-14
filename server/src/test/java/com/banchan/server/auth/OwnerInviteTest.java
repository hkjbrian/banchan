package com.banchan.server.auth;

import com.banchan.server.common.BusinessException;
import com.banchan.server.store.Store;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OwnerInviteTest {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 9, 12, 0);

    Store store(long id) {
        Store store = Store.create("반찬가게", "shop-" + id, "02-123-4567",
                LocalTime.of(9, 0), LocalTime.of(19, 30), Set.of(DayOfWeek.MONDAY));
        ReflectionTestUtils.setField(store, "id", id);
        return store;
    }

    @Test
    void expiresSevenDaysAfterIssue() {
        OwnerInvite invite = OwnerInvite.issue(store(1), "hash", NOW);

        assertThat(invite.getExpiresAt()).isEqualTo(NOW.plusDays(7));
    }

    @Test
    void useRecordsOwnerAndTime() {
        OwnerInvite invite = OwnerInvite.issue(store(1), "hash", NOW);
        Owner owner = Owner.create(1L, "김사장");

        invite.use(owner, NOW.plusDays(1));

        assertThat(invite.getUsedAt()).isEqualTo(NOW.plusDays(1));
        assertThat(invite.getUsedBy()).isSameAs(owner);
    }

    @Test
    void useAtExpiryIsRejected() {
        OwnerInvite invite = OwnerInvite.issue(store(1), "hash", NOW);

        assertThatThrownBy(() -> invite.use(Owner.create(1L, "김사장"), NOW.plusDays(7)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.INVITE_EXPIRED));
    }

    @Test
    void joinStoreIsIdempotentForSameStoreAndRejectsAnother() {
        Owner owner = Owner.create(1L, "김사장");
        owner.joinStore(store(1));

        owner.joinStore(store(1));

        assertThat(owner.getStore().getId()).isEqualTo(1L);
        assertThatThrownBy(() -> owner.joinStore(store(2)))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(AuthErrorCode.ALREADY_JOINED_OTHER_STORE));
    }
}
