package com.chirag.service_request_platform.dto.request;

import jakarta.validation.constraints.NotNull;

public record AssignRequestDto(
        @NotNull Long assigneeUserId
) {
}
