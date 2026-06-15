package com.chirag.service_request_platform.dto.request;

import com.chirag.service_request_platform.enums.RequestStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateStatusDto(
        @NotNull RequestStatus status
) {
}
