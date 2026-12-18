package com.sellerhub.catalog.dto;

import com.sellerhub.catalog.entity.Role;

public record AuthResponse(
        String token,
        String userId,
        String email,
        String fullName,
        Role role
) {
}
