package dev.fairbook.api.dto;

import jakarta.validation.constraints.NotBlank;

public record CancelBookingRequest(@NotBlank String requestId) {
}
