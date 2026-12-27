package dev.fairbook.service;

import java.time.Duration;
import java.util.List;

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
import dev.fairbook.persistence.BookingEntity;
import dev.fairbook.persistence.BookingJpaRepository;
import dev.fairbook.persistence.EventEntity;
import dev.fairbook.persistence.EventJpaRepository;
import dev.fairbook.persistence.HoldEntity;
import dev.fairbook.persistence.HoldJpaRepository;
import dev.fairbook.persistence.IdempotencyEntity;
import dev.fairbook.persistence.IdempotencyJpaRepository;

/**
 * Single-writer facade: engine decides, Postgres persists, Redis tracks hold TTL.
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
    private final Object lock = new Object();

    public BookingService(
            BookingEngine engine,
            Clock clock,
            @Value("${fairbook.hold-ttl}") Duration holdTtl,
            EventJpaRepository eventRepo,
            HoldJpaRepository holdRepo,
            BookingJpaRepository bookingRepo,
            IdempotencyJpaRepository idempotencyRepo,
            HoldTtlStore holdTtlStore) {
        this.engine = engine;
        this.clock = clock;
        this.holdTtl = holdTtl;
        this.eventRepo = eventRepo;
        this.holdRepo = holdRepo;
        this.bookingRepo = bookingRepo;
        this.idempotencyRepo = idempotencyRepo;
        this.holdTtlStore = holdTtlStore;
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

    @Transactional
    public HoldResult hold(HoldRequest request) {
        synchronized (lock) {
            boolean firstSeen = engine.holdResultFor(request.requestId()).isEmpty();
            HoldResult result = engine.hold(request);
            if (firstSeen) {
                persistHoldResult(result);
                if (result.isHeld()) {
                    Hold hold = result.hold().orElseThrow();
                    holdTtlStore.track(hold.holdId(), holdTtl);
                }
            }
            return result;
        }
    }

    @Transactional
    public ConfirmResult confirm(String requestId, String holdId) {
        synchronized (lock) {
            boolean firstSeen = engine.confirmResultFor(requestId).isEmpty();
            ConfirmResult result = engine.confirm(requestId, holdId);
            if (firstSeen) {
                persistConfirmResult(result, holdId);
                holdTtlStore.clear(holdId);
            }
            return result;
        }
    }

    @Transactional
    public CancelResult cancel(String requestId, String bookingId) {
        synchronized (lock) {
            boolean firstSeen = true; // cancel ledger checked inside engine; detect via repo
            if (idempotencyRepo.existsById(requestId)) {
                firstSeen = false;
            }
            CancelResult result = engine.cancel(requestId, bookingId);
            if (firstSeen) {
                persistCancelResult(result, bookingId);
            }
            return result;
        }
    }

    @Transactional
    public int expireDueHolds() {
        synchronized (lock) {
            List<Hold> before = holdRepo.findByStatus(BookingStatus.HELD.name()).stream()
                    .map(h -> h.getHoldId())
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
        } else {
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
