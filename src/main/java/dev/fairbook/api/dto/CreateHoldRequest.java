package dev.fairbook.api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record CreateHoldRequest(
        @NotBlank String requestId,
        @NotBlank String eventId,
        @NotBlank String userId,
        @Min(1) int quantity) {
}
