package dev.fairbook.engine.model;

/**
 * Lifecycle statuses for a booking attempt (Phase 1 engine).
 * QUEUED is reserved for the waiting room (Phase 3).
 */
public enum BookingStatus {
    HELD,
    CONFIRMED,
    REJECTED,
    EXPIRED,
    CANCELLED
}
