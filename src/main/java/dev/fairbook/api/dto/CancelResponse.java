package dev.fairbook.api.dto;

public record CancelResponse(String requestId, String status, String rejectReason) {
}
