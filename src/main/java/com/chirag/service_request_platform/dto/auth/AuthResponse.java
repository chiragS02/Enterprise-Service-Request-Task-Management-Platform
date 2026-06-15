package com.chirag.service_request_platform.dto.auth;

import com.chirag.service_request_platform.enums.Role;

public record AuthResponse(
        String token,
        Long userId,
        String name,
        String email,
        Role role
) {
}
