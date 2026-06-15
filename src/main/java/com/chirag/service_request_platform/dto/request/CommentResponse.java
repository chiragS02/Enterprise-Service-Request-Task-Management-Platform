package com.chirag.service_request_platform.dto.request;

import java.time.LocalDateTime;

public record CommentResponse(
        Long id,
        String commentText,
        Long createdById,
        String createdByName,
        LocalDateTime createdAt
) {
}
