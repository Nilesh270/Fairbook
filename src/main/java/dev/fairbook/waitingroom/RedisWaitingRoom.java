package dev.fairbook.waitingroom;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
@Profile("!test")
public class RedisWaitingRoom implements WaitingRoom {

    private static final String QUEUE_PREFIX = "fairbook:wait:queue:";
    private static final String PENDING_PREFIX = "fairbook:wait:pending:";
    private static final String EVENTS_SET = "fairbook:wait:events";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final int maxQueueSize;

    public RedisWaitingRoom(
            StringRedisTemplate redis,
            ObjectMapper objectMapper,
            @Value("${fairbook.waiting-room.max-queue-size:1000}") int maxQueueSize) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.maxQueueSize = maxQueueSize;
    }

    @Override
    public boolean enqueue(QueuedHoldRequest request) {
        if (Boolean.TRUE.equals(redis.hasKey(PENDING_PREFIX + request.requestId()))) {
            return true;
        }
        String queueKey = QUEUE_PREFIX + request.eventId();
        Long depth = redis.opsForList().size(queueKey);
        if (depth != null && depth >= maxQueueSize) {
            return false;
        }
        String json = toJson(request);
        redis.opsForValue().set(PENDING_PREFIX + request.requestId(), json);
        redis.opsForList().rightPush(queueKey, json);
        redis.opsForSet().add(EVENTS_SET, request.eventId());
        return true;
    }

    @Override
    public Optional<QueuedHoldRequest> findPending(String requestId) {
        String json = redis.opsForValue().get(PENDING_PREFIX + requestId);
        if (json == null) {
            return Optional.empty();
        }
        return Optional.of(fromJson(json));
    }

    @Override
    public boolean isPending(String requestId) {
        return Boolean.TRUE.equals(redis.hasKey(PENDING_PREFIX + requestId));
    }

    @Override
    public long depth(String eventId) {
        Long size = redis.opsForList().size(QUEUE_PREFIX + eventId);
        return size == null ? 0 : size;
    }

    @Override
    public List<String> eventIdsWithDepth() {
        Set<String> members = redis.opsForSet().members(EVENTS_SET);
        if (members == null || members.isEmpty()) {
            return List.of();
        }
        List<String> active = new ArrayList<>();
        for (String eventId : members) {
            if (depth(eventId) > 0) {
                active.add(eventId);
            }
        }
        return active;
    }

    @Override
    public List<QueuedHoldRequest> dequeue(String eventId, int limit) {
        if (limit < 1) {
            return List.of();
        }
        String queueKey = QUEUE_PREFIX + eventId;
        List<QueuedHoldRequest> batch = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            String json = redis.opsForList().leftPop(queueKey);
            if (json == null) {
                break;
            }
            QueuedHoldRequest request = fromJson(json);
            redis.delete(PENDING_PREFIX + request.requestId());
            batch.add(request);
        }
        if (depth(eventId) == 0) {
            redis.opsForSet().remove(EVENTS_SET, eventId);
        }
        return batch;
    }

    private String toJson(QueuedHoldRequest request) {
        try {
            return objectMapper.writeValueAsString(request);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize queued hold", ex);
        }
    }

    private QueuedHoldRequest fromJson(String json) {
        try {
            return objectMapper.readValue(json, QueuedHoldRequest.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize queued hold", ex);
        }
    }
}
