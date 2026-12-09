package com.banchan.server.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PhoneNumberTest {

    @ParameterizedTest
    @ValueSource(strings = {"010-1234-5678", "010 1234 5678", "01012345678"})
    void normalizesFormats(String raw) {
        assertThat(PhoneNumber.normalize(raw)).isEqualTo("01012345678");
    }

    @Test
    void rejectsNonMobile() {
        assertThatThrownBy(() -> PhoneNumber.normalize("02-123-4567"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void rejectsNull() {
        assertThatThrownBy(() -> PhoneNumber.normalize(null))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void masksMiddle() {
        assertThat(PhoneNumber.mask("01012345678")).isEqualTo("010-****-5678");
    }

    @Test
    void masksTenDigitsWithThreeStars() {
        assertThat(PhoneNumber.mask("0111234567")).isEqualTo("011-***-4567");
    }
}
