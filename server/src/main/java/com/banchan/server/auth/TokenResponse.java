package com.banchan.server.auth;

public record TokenResponse(String accessToken, String refreshToken, String role, Long storeId) {
}
