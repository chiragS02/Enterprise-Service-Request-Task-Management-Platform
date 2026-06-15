package com.chirag.service_request_platform.dto.request;

import com.chirag.service_request_platform.enums.RequestStatus;
import java.time.LocalDateTime;
import java.util.List;

public record ServiceRequestResponse(
        Long id,
        String title,
        String description,
        RequestStatus status,
        Long createdById,
        String createdByName,
        Long assignedToId,
        String assignedToName,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<CommentResponse> comments
) {
}
