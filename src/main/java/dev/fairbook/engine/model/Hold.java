package dev.fairbook.engine.model;

import java.time.Instant;
import java.util.Objects;

public final class Hold {

    private final String holdId;
    private final String requestId;
    private final String eventId;
    private final String userId;
    private final int quantity;
    private final Instant expiresAt;
    private final BookingStatus status;

    public Hold(
            String holdId,
            String requestId,
            String eventId,
            String userId,
            int quantity,
            Instant expiresAt,
            BookingStatus status) {
        this.holdId = Objects.requireNonNull(holdId);
        this.requestId = Objects.requireNonNull(requestId);
        this.eventId = Objects.requireNonNull(eventId);
        this.userId = Objects.requireNonNull(userId);
        this.quantity = quantity;
        this.expiresAt = Objects.requireNonNull(expiresAt);
        this.status = Objects.requireNonNull(status);
    }

    public String holdId() {
        return holdId;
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

    public Instant expiresAt() {
        return expiresAt;
    }

    public BookingStatus status() {
        return status;
    }

    public Hold withStatus(BookingStatus newStatus) {
        return new Hold(holdId, requestId, eventId, userId, quantity, expiresAt, newStatus);
    }
}
