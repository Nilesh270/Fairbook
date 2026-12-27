package dev.fairbook.api.dto;

import jakarta.validation.constraints.NotBlank;

public record ConfirmHoldRequest(@NotBlank String requestId) {
}
