package com.banchan.server.auth;

public record OwnerPrincipal(Long ownerId, Role role, Long storeId) {
}
