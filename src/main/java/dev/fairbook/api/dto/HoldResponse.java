package dev.fairbook.api.dto;

import java.time.Instant;

public record HoldResponse(
        String requestId,
        String status,
        String holdId,
        String eventId,
        String userId,
        Integer quantity,
        Instant expiresAt,
        String rejectReason) {
}
