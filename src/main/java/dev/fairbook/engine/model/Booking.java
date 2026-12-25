package dev.fairbook.engine.model;

import java.util.Objects;

public final class Booking {

    private final String bookingId;
    private final String holdId;
    private final String requestId;
    private final String eventId;
    private final String userId;
    private final int quantity;
    private final BookingStatus status;

    public Booking(
            String bookingId,
            String holdId,
            String requestId,
            String eventId,
            String userId,
            int quantity,
            BookingStatus status) {
        this.bookingId = Objects.requireNonNull(bookingId);
        this.holdId = Objects.requireNonNull(holdId);
        this.requestId = Objects.requireNonNull(requestId);
        this.eventId = Objects.requireNonNull(eventId);
        this.userId = Objects.requireNonNull(userId);
        this.quantity = quantity;
        this.status = Objects.requireNonNull(status);
    }

    public String bookingId() {
        return bookingId;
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

    public BookingStatus status() {
        return status;
    }

    public Booking withStatus(BookingStatus newStatus) {
        return new Booking(bookingId, holdId, requestId, eventId, userId, quantity, newStatus);
    }
}
