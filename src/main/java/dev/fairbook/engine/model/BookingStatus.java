package dev.fairbook.engine.model;

/** Lifecycle statuses for a booking attempt. */
public enum BookingStatus {
    QUEUED,
    HELD,
    CONFIRMED,
    REJECTED,
    EXPIRED,
    CANCELLED
}
