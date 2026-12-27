package dev.fairbook.service;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import dev.fairbook.engine.BookingEngine;
import dev.fairbook.engine.model.Booking;
import dev.fairbook.engine.model.BookingStatus;
import dev.fairbook.engine.model.CancelResult;
import dev.fairbook.engine.model.ConfirmResult;
import dev.fairbook.engine.model.Event;
import dev.fairbook.engine.model.Hold;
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

@Component
public class BookingEngineLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BookingEngineLoader.class);

    private final BookingEngine engine;
    private final EventJpaRepository events;
    private final HoldJpaRepository holds;
    private final BookingJpaRepository bookings;
    private final IdempotencyJpaRepository idempotency;

    public BookingEngineLoader(
            BookingEngine engine,
            EventJpaRepository events,
            HoldJpaRepository holds,
            BookingJpaRepository bookings,
            IdempotencyJpaRepository idempotency) {
        this.engine = engine;
        this.events = events;
        this.holds = holds;
        this.bookings = bookings;
        this.idempotency = idempotency;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<Event> durableEvents = events.findAll().stream()
                .map(e -> new Event(e.getId(), e.getName(), e.getCapacity()))
                .toList();

        List<Hold> durableHolds = holds.findAll().stream().map(this::toHold).toList();
        List<Booking> durableBookings = bookings.findAll().stream().map(this::toBooking).toList();

        List<HoldResult> holdResults = new ArrayList<>();
        List<ConfirmResult> confirmResults = new ArrayList<>();
        List<CancelResult> cancelResults = new ArrayList<>();
        for (IdempotencyEntity row : idempotency.findAll()) {
            switch (row.getOperation()) {
                case "HOLD" -> holdResults.add(toHoldResult(row, durableHolds));
                case "CONFIRM" -> confirmResults.add(toConfirmResult(row, durableBookings));
                case "CANCEL" -> cancelResults.add(toCancelResult(row));
                default -> log.warn("Unknown idempotency operation {}", row.getOperation());
            }
        }

        engine.rehydrate(durableEvents, durableHolds, durableBookings, holdResults, confirmResults, cancelResults);
        log.info(
                "Rehydrated booking engine: events={}, holds={}, bookings={}, idempotency={}",
                durableEvents.size(),
                durableHolds.size(),
                durableBookings.size(),
                holdResults.size() + confirmResults.size() + cancelResults.size());
    }

    private Hold toHold(HoldEntity entity) {
        return new Hold(
                entity.getHoldId(),
                entity.getRequestId(),
                entity.getEventId(),
                entity.getUserId(),
                entity.getQuantity(),
                entity.getExpiresAt(),
                BookingStatus.valueOf(entity.getStatus()));
    }

    private Booking toBooking(BookingEntity entity) {
        return new Booking(
                entity.getBookingId(),
                entity.getHoldId(),
                entity.getRequestId(),
                entity.getEventId(),
                entity.getUserId(),
                entity.getQuantity(),
                BookingStatus.valueOf(entity.getStatus()));
    }

    private HoldResult toHoldResult(IdempotencyEntity row, List<Hold> durableHolds) {
        if ("HELD".equals(row.getStatus())) {
            Hold hold = durableHolds.stream()
                    .filter(h -> h.holdId().equals(row.getHoldId()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Missing hold for " + row.getRequestId()));
            return HoldResult.held(hold);
        }
        return HoldResult.rejected(row.getRequestId(), RejectReason.valueOf(row.getRejectReason()));
    }

    private ConfirmResult toConfirmResult(IdempotencyEntity row, List<Booking> durableBookings) {
        if ("CONFIRMED".equals(row.getStatus())) {
            Booking booking = durableBookings.stream()
                    .filter(b -> b.bookingId().equals(row.getBookingId()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Missing booking for " + row.getRequestId()));
            return ConfirmResult.confirmed(row.getRequestId(), booking);
        }
        return ConfirmResult.rejected(row.getRequestId(), RejectReason.valueOf(row.getRejectReason()));
    }

    private CancelResult toCancelResult(IdempotencyEntity row) {
        if ("CANCELLED".equals(row.getStatus())) {
            return CancelResult.cancelled(row.getRequestId());
        }
        return CancelResult.rejected(row.getRequestId(), RejectReason.valueOf(row.getRejectReason()));
    }
}
