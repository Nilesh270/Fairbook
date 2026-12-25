package dev.fairbook.engine.model;

import java.util.Objects;

/** Client request to hold tickets for an event. */
public final class HoldRequest {

    private final String requestId;
    private final String eventId;
    private final String userId;
    private final int quantity;

    public HoldRequest(String requestId, String eventId, String userId, int quantity) {
        this.requestId = requireNonBlank(requestId, "requestId");
        this.eventId = requireNonBlank(eventId, "eventId");
        this.userId = requireNonBlank(userId, "userId");
        if (quantity < 1) {
            throw new IllegalArgumentException("quantity must be >= 1");
        }
        this.quantity = quantity;
    }

    public String requestId() {
        return requestId;
    }

    public String eventId() {
        return eventId;
    }

    public String userId() {
        return userId;
    }

    public int quantity() {
        return quantity;
    }

    private static String requireNonBlank(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}
