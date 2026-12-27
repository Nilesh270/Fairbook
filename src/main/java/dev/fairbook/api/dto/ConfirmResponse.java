package dev.fairbook.api.dto;

public record ConfirmResponse(
        String requestId,
        String status,
        String bookingId,
        String holdId,
        String eventId,
        Integer quantity,
        String rejectReason) {
}
