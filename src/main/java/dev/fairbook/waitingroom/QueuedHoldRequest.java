package dev.fairbook.waitingroom;

/** Snapshot of a hold request waiting for admission. */
public record QueuedHoldRequest(
        String requestId, String eventId, String userId, int quantity, long enqueuedAtEpochMs) {
}
