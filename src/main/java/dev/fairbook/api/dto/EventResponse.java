package dev.fairbook.api.dto;

public record EventResponse(String id, String name, int capacity, int remaining, long queueDepth) {
}
