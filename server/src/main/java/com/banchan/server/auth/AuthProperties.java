package com.banchan.server.auth;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.util.Set;

@Validated
@ConfigurationProperties(prefix = "app.auth")
public record AuthProperties(
        @NotBlank String jwtSecret,
        @NotBlank String kakaoAppId,
        @DefaultValue("30") long accessTokenMinutes,
        @DefaultValue("30") long refreshTokenDays,
        @DefaultValue Set<Long> operatorKakaoIds
) {

    public boolean isOperator(Long kakaoId) {
        return operatorKakaoIds.contains(kakaoId);
    }
}
