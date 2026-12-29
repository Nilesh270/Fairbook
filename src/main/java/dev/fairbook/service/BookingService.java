package dev.fairbook.service;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.fairbook.engine.BookingEngine;
import dev.fairbook.engine.Clock;
import dev.fairbook.engine.model.Booking;
import dev.fairbook.engine.model.BookingStatus;
import dev.fairbook.engine.model.CancelResult;
import dev.fairbook.engine.model.ConfirmResult;
import dev.fairbook.engine.model.Event;
import dev.fairbook.engine.model.Hold;
import dev.fairbook.engine.model.HoldRequest;
import dev.fairbook.engine.model.HoldResult;
import dev.fairbook.engine.model.RejectReason;
import dev.fairbook.persistence.BookingEntity;
import dev.fairbook.persistence.BookingJpaRepository;
import dev.fairbook.persistence.EventEntity;
import dev.fairbook.persistence.EventJpaRepository;
import dev.fairbook.persistence.HoldEntity;
import dev.fairbook.persistence.HoldJpaRepository;
import dev.fairbook.persistence.IdempotencyEntity;
import dev.fairbook.persistence.IdempotencyJpaRepository;
import dev.fairbook.waitingroom.QueuedHoldRequest;
import dev.fairbook.waitingroom.WaitingRoom;

/**
 * Single-writer facade: waiting room under load, engine decides, Postgres persists, Redis TTL.
 */
@Service
public class BookingService {

    private final BookingEngine engine;
    private final Clock clock;
    private final Duration holdTtl;
    private final EventJpaRepository eventRepo;
    private final HoldJpaRepository holdRepo;
    private final BookingJpaRepository bookingRepo;
    private final IdempotencyJpaRepository idempotencyRepo;
    private final HoldTtlStore holdTtlStore;
    private final WaitingRoom waitingRoom;
    private final BookingMetrics metrics;
    private final boolean waitingRoomEnabled;
    private final int maxDirectConcurrent;
    private final Object lock = new Object();
    private final ConcurrentHashMap<String, AtomicInteger> activeByEvent = new ConcurrentHashMap<>();

    public BookingService(
            BookingEngine engine,
            Clock clock,
            @Value("${fairbook.hold-ttl}") Duration holdTtl,
            @Value("${fairbook.waiting-room.enabled:true}") boolean waitingRoomEnabled,
            @Value("${fairbook.waiting-room.max-direct-concurrent:2}") int maxDirectConcurrent,
            EventJpaRepository eventRepo,
            HoldJpaRepository holdRepo,
            BookingJpaRepository bookingRepo,
            IdempotencyJpaRepository idempotencyRepo,
            HoldTtlStore holdTtlStore,
            WaitingRoom waitingRoom,
            BookingMetrics metrics) {
        this.engine = engine;
        this.clock = clock;
        this.holdTtl = holdTtl;
        this.waitingRoomEnabled = waitingRoomEnabled;
        this.maxDirectConcurrent = maxDirectConcurrent;
        this.eventRepo = eventRepo;
        this.holdRepo = holdRepo;
        this.bookingRepo = bookingRepo;
        this.idempotencyRepo = idempotencyRepo;
        this.holdTtlStore = holdTtlStore;
        this.waitingRoom = waitingRoom;
        this.metrics = metrics;
    }

    public List<Event> listEvents() {
        return eventRepo.findAll().stream()
                .map(e -> new Event(e.getId(), e.getName(), e.getCapacity()))
                .toList();
    }

    public Event requireEvent(String eventId) {
        EventEntity entity = eventRepo.findById(eventId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown event: " + eventId));
        return new Event(entity.getId(), entity.getName(), entity.getCapacity());
    }

    public int remaining(String eventId) {
        synchronized (lock) {
            return engine.remaining(eventId);
        }
    }

    public long queueDepth(String eventId) {
        return waitingRoom.depth(eventId);
    }

    /**
     * Public hold entry: may return QUEUED under overload, else processes immediately.
     */
    public HoldResult requestHold(HoldRequest request) {
        Optional<HoldResult> existing = engine.holdResultFor(request.requestId());
        if (existing.isPresent()) {
            return existing.get();
        }
        if (waitingRoom.isPending(request.requestId())) {
            return HoldResult.queued(request.requestId());
        }
        if (!eventRepo.existsById(request.eventId())) {
            HoldResult rejected = HoldResult.rejected(request.requestId(), RejectReason.UNKNOWN_EVENT);
            // Persist via normal hold path for idempotency consistency
            return hold(request);
        }

        if (waitingRoomEnabled && shouldEnqueue(request.eventId())) {
            QueuedHoldRequest queued = new QueuedHoldRequest(
                    request.requestId(),
                    request.eventId(),
                    request.userId(),
                    request.quantity(),
                    clock.now().toEpochMilli());
            if (!waitingRoom.enqueue(queued)) {
                metrics.holdOverload();
                return HoldResult.rejected(request.requestId(), RejectReason.OVERLOAD);
            }
            metrics.holdQueued();
            return HoldResult.queued(request.requestId());
        }

        return hold(request);
    }

    @Transactional
    public HoldResult hold(HoldRequest request) {
        AtomicInteger active = activeByEvent.computeIfAbsent(request.eventId(), id -> new AtomicInteger());
        active.incrementAndGet();
        try {
            synchronized (lock) {
                boolean firstSeen = engine.holdResultFor(request.requestId()).isEmpty();
                HoldResult result = engine.hold(request);
                if (firstSeen) {
                    persistHoldResult(result);
                    if (result.isHeld()) {
                        Hold hold = result.hold().orElseThrow();
                        holdTtlStore.track(hold.holdId(), holdTtl);
                        metrics.holdHeld();
                    } else {
                        metrics.holdRejected();
                    }
                }
                return result;
            }
        } finally {
            active.decrementAndGet();
        }
    }

    /**
     * Admits up to {@code limit} queued holds for an event (FIFO).
     */
    public int admitQueued(String eventId, int limit) {
        List<QueuedHoldRequest> batch = waitingRoom.dequeue(eventId, limit);
        for (QueuedHoldRequest queued : batch) {
            hold(new HoldRequest(queued.requestId(), queued.eventId(), queued.userId(), queued.quantity()));
        }
        return batch.size();
    }

    public List<String> eventsWithQueue() {
        return waitingRoom.eventIdsWithDepth();
    }

    public Optional<HoldResult> lookupHoldRequest(String requestId) {
        Optional<HoldResult> done = engine.holdResultFor(requestId);
        if (done.isPresent()) {
            return done;
        }
        if (waitingRoom.isPending(requestId)) {
            return Optional.of(HoldResult.queued(requestId));
        }
        return Optional.empty();
    }

    @Transactional
    public ConfirmResult confirm(String requestId, String holdId) {
        synchronized (lock) {
            boolean firstSeen = engine.confirmResultFor(requestId).isEmpty();
            ConfirmResult result = engine.confirm(requestId, holdId);
            if (firstSeen) {
                persistConfirmResult(result, holdId);
                holdTtlStore.clear(holdId);
                if (result.isConfirmed()) {
                    metrics.confirmed();
                }
            }
            return result;
        }
    }

    @Transactional
    public CancelResult cancel(String requestId, String bookingId) {
        synchronized (lock) {
            boolean firstSeen = !idempotencyRepo.existsById(requestId);
            CancelResult result = engine.cancel(requestId, bookingId);
            if (firstSeen) {
                persistCancelResult(result, bookingId);
                if (result.isCancelled()) {
                    metrics.cancelled();
                }
            }
            return result;
        }
    }

    @Transactional
    public int expireDueHolds() {
        synchronized (lock) {
            List<Hold> before = holdRepo.findByStatus(BookingStatus.HELD.name()).stream()
                    .map(HoldEntity::getHoldId)
                    .map(id -> engine.hold(id).orElse(null))
                    .filter(h -> h != null)
                    .toList();
            int expired = engine.expireDueHolds();
            if (expired > 0) {
                for (Hold hold : before) {
                    Hold current = engine.hold(hold.holdId()).orElse(null);
                    if (current != null && current.status() == BookingStatus.EXPIRED) {
                        holdRepo.findById(hold.holdId()).ifPresent(entity -> {
                            entity.setStatus(BookingStatus.EXPIRED.name());
                            holdRepo.save(entity);
                        });
                        holdTtlStore.clear(hold.holdId());
                    }
                }
            }
            return expired;
        }
    }

    public Hold requireHold(String holdId) {
        synchronized (lock) {
            return engine.hold(holdId)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown hold: " + holdId));
        }
    }

    public Booking requireBooking(String bookingId) {
        synchronized (lock) {
            return engine.booking(bookingId)
                    .orElseThrow(() -> new IllegalArgumentException("Unknown booking: " + bookingId));
        }
    }

    private boolean shouldEnqueue(String eventId) {
        if (waitingRoom.depth(eventId) > 0) {
            return true;
        }
        int active = activeByEvent.getOrDefault(eventId, new AtomicInteger()).get();
        return active >= maxDirectConcurrent;
    }

    private void persistHoldResult(HoldResult result) {
        if (result.isHeld()) {
            Hold hold = result.hold().orElseThrow();
            holdRepo.save(new HoldEntity(
                    hold.holdId(),
                    hold.requestId(),
                    hold.eventId(),
                    hold.userId(),
                    hold.quantity(),
                    hold.expiresAt(),
                    hold.status().name()));
            idempotencyRepo.save(new IdempotencyEntity(
                    result.requestId(),
                    "HOLD",
                    BookingStatus.HELD.name(),
                    null,
                    hold.holdId(),
                    null,
                    clock.now()));
        } else if (!result.isQueued()) {
            idempotencyRepo.save(new IdempotencyEntity(
                    result.requestId(),
                    "HOLD",
                    BookingStatus.REJECTED.name(),
                    result.rejectReason().orElseThrow().name(),
                    null,
                    null,
                    clock.now()));
        }
    }

    private void persistConfirmResult(ConfirmResult result, String holdId) {
        if (result.isConfirmed()) {
            Booking booking = result.booking().orElseThrow();
            holdRepo.findById(holdId).ifPresent(entity -> {
                entity.setStatus(BookingStatus.CONFIRMED.name());
                holdRepo.save(entity);
            });
            bookingRepo.save(new BookingEntity(
                    booking.bookingId(),
                    booking.holdId(),
                    booking.requestId(),
                    booking.eventId(),
                    booking.userId(),
                    booking.quantity(),
                    booking.status().name()));
            idempotencyRepo.save(new IdempotencyEntity(
                    result.requestId(),
                    "CONFIRM",
                    BookingStatus.CONFIRMED.name(),
                    null,
                    holdId,
                    booking.bookingId(),
                    clock.now()));
        } else {
            idempotencyRepo.save(new IdempotencyEntity(
                    result.requestId(),
                    "CONFIRM",
                    BookingStatus.REJECTED.name(),
                    result.rejectReason().orElseThrow().name(),
                    holdId,
                    null,
                    clock.now()));
        }
    }

    private void persistCancelResult(CancelResult result, String bookingId) {
        if (result.isCancelled()) {
            bookingRepo.findById(bookingId).ifPresent(entity -> {
                entity.setStatus(BookingStatus.CANCELLED.name());
                bookingRepo.save(entity);
            });
            idempotencyRepo.save(new IdempotencyEntity(
                    result.requestId(),
                    "CANCEL",
                    BookingStatus.CANCELLED.name(),
                    null,
                    null,
                    bookingId,
                    clock.now()));
        } else {
            idempotencyRepo.save(new IdempotencyEntity(
                    result.requestId(),
                    "CANCEL",
                    BookingStatus.REJECTED.name(),
                    result.rejectReason().orElseThrow().name(),
                    null,
                    bookingId,
                    clock.now()));
        }
    }
}
