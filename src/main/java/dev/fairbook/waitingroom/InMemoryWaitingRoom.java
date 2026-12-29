package dev.fairbook.waitingroom;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("test")
public class InMemoryWaitingRoom implements WaitingRoom {

    private final int maxQueueSize;
    private final Map<String, ConcurrentLinkedQueue<QueuedHoldRequest>> queues = new ConcurrentHashMap<>();
    private final Map<String, QueuedHoldRequest> byRequestId = new ConcurrentHashMap<>();

    public InMemoryWaitingRoom(@Value("${fairbook.waiting-room.max-queue-size:1000}") int maxQueueSize) {
        this.maxQueueSize = maxQueueSize;
    }

    @Override
    public synchronized boolean enqueue(QueuedHoldRequest request) {
        if (byRequestId.containsKey(request.requestId())) {
            return true;
        }
        ConcurrentLinkedQueue<QueuedHoldRequest> queue =
                queues.computeIfAbsent(request.eventId(), id -> new ConcurrentLinkedQueue<>());
        if (queue.size() >= maxQueueSize) {
            return false;
        }
        queue.add(request);
        byRequestId.put(request.requestId(), request);
        return true;
    }

    @Override
    public Optional<QueuedHoldRequest> findPending(String requestId) {
        return Optional.ofNullable(byRequestId.get(requestId));
    }

    @Override
    public boolean isPending(String requestId) {
        return byRequestId.containsKey(requestId);
    }

    @Override
    public long depth(String eventId) {
        ConcurrentLinkedQueue<QueuedHoldRequest> queue = queues.get(eventId);
        return queue == null ? 0 : queue.size();
    }

    @Override
    public List<String> eventIdsWithDepth() {
        List<String> ids = new ArrayList<>();
        for (Map.Entry<String, ConcurrentLinkedQueue<QueuedHoldRequest>> entry : queues.entrySet()) {
            if (!entry.getValue().isEmpty()) {
                ids.add(entry.getKey());
            }
        }
        return ids;
    }

    @Override
    public synchronized List<QueuedHoldRequest> dequeue(String eventId, int limit) {
        ConcurrentLinkedQueue<QueuedHoldRequest> queue = queues.get(eventId);
        if (queue == null || limit < 1) {
            return List.of();
        }
        List<QueuedHoldRequest> batch = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            QueuedHoldRequest next = queue.poll();
            if (next == null) {
                break;
            }
            byRequestId.remove(next.requestId());
            batch.add(next);
        }
        return batch;
    }
}
