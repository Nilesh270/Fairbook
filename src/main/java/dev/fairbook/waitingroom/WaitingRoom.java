package dev.fairbook.waitingroom;

import java.util.List;
import java.util.Optional;

/**
 * Per-event FIFO waiting room for hold requests under overload.
 */
public interface WaitingRoom {

    /**
     * @return true if enqueued, false if queue is full (overload)
     */
    boolean enqueue(QueuedHoldRequest request);

    Optional<QueuedHoldRequest> findPending(String requestId);

    boolean isPending(String requestId);

    long depth(String eventId);

    List<String> eventIdsWithDepth();

    /**
     * Pops up to {@code limit} oldest requests for the event (FIFO).
     */
    List<QueuedHoldRequest> dequeue(String eventId, int limit);
}
