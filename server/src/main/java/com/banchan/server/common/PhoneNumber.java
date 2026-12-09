package com.banchan.server.common;

import java.util.regex.Pattern;

public final class PhoneNumber {

    private static final Pattern MOBILE = Pattern.compile("^01[016789]\\d{7,8}$");

    private PhoneNumber() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            throw new BusinessException(CommonErrorCode.INVALID_PHONE);
        }
        String digits = raw.replaceAll("\\D", "");
        if (!MOBILE.matcher(digits).matches()) {
            throw new BusinessException(CommonErrorCode.INVALID_PHONE);
        }
        return digits;
    }

    /** 정규화된 번호를 "010-****-5678"(11자리) / "011-***-5678"(10자리)로 가린다. */
    public static String mask(String normalized) {
        int middleLength = normalized.length() - 7;
        return normalized.substring(0, 3) + "-" + "*".repeat(middleLength) + "-" + normalized.substring(normalized.length() - 4);
    }
}
