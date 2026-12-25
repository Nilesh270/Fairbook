package dev.fairbook.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.fairbook.engine.model.BookingStatus;
import dev.fairbook.engine.model.CancelResult;
import dev.fairbook.engine.model.ConfirmResult;
import dev.fairbook.engine.model.Event;
import dev.fairbook.engine.model.HoldRequest;
import dev.fairbook.engine.model.HoldResult;
import dev.fairbook.engine.model.RejectReason;

class BookingEngineTest {

    private FixedClock clock;
    private BookingEngine engine;

    @BeforeEach
    void setUp() {
        clock = new FixedClock(Instant.parse("2026-01-01T10:00:00Z"));
        engine = new BookingEngine(clock, Duration.ofMinutes(3), 6);
        engine.addEvent(new Event("EVT1", "Demo Night", 10));
    }

    @Test
    void holdReservesCapacityAllOrNothing() {
        HoldResult held = engine.hold(new HoldRequest("r1", "EVT1", "u1", 6));
        assertTrue(held.isHeld());
        assertEquals(4, engine.remaining("EVT1"));

        HoldResult rejected = engine.hold(new HoldRequest("r2", "EVT1", "u2", 5));
        assertFalse(rejected.isHeld());
        assertEquals(RejectReason.INSUFFICIENT_CAPACITY, rejected.rejectReason().orElseThrow());
        assertEquals(4, engine.remaining("EVT1"));
    }

    @Test
    void confirmMovesHoldToBooking() {
        HoldResult held = engine.hold(new HoldRequest("r1", "EVT1", "u1", 2));
        String holdId = held.hold().orElseThrow().holdId();

        ConfirmResult confirmed = engine.confirm("c1", holdId);
        assertTrue(confirmed.isConfirmed());
        assertEquals(8, engine.remaining("EVT1"));
        assertEquals(BookingStatus.CONFIRMED, confirmed.booking().orElseThrow().status());
    }

    @Test
    void expiredHoldCannotBeConfirmedAndReturnsCapacity() {
        HoldResult held = engine.hold(new HoldRequest("r1", "EVT1", "u1", 3));
        String holdId = held.hold().orElseThrow().holdId();

        clock.advanceSeconds(181);
        ConfirmResult late = engine.confirm("c1", holdId);

        assertFalse(late.isConfirmed());
        assertEquals(RejectReason.HOLD_EXPIRED, late.rejectReason().orElseThrow());
        assertEquals(10, engine.remaining("EVT1"));
        assertEquals(BookingStatus.EXPIRED, engine.hold(holdId).orElseThrow().status());
    }

    @Test
    void cancelFreesConfirmedTickets() {
        HoldResult held = engine.hold(new HoldRequest("r1", "EVT1", "u1", 5));
        ConfirmResult confirmed = engine.confirm("c1", held.hold().orElseThrow().holdId());
        String bookingId = confirmed.booking().orElseThrow().bookingId();

        CancelResult cancelled = engine.cancel("x1", bookingId);
        assertTrue(cancelled.isCancelled());
        assertEquals(10, engine.remaining("EVT1"));
    }

    @Test
    void holdRequestIdIsIdempotent() {
        HoldResult first = engine.hold(new HoldRequest("same", "EVT1", "u1", 2));
        HoldResult second = engine.hold(new HoldRequest("same", "EVT1", "u1", 2));

        assertTrue(first.isHeld());
        assertEquals(first.hold().orElseThrow().holdId(), second.hold().orElseThrow().holdId());
        assertEquals(8, engine.remaining("EVT1"));
    }

    @Test
    void confirmRequestIdIsIdempotent() {
        HoldResult held = engine.hold(new HoldRequest("r1", "EVT1", "u1", 1));
        String holdId = held.hold().orElseThrow().holdId();

        ConfirmResult first = engine.confirm("c-same", holdId);
        ConfirmResult second = engine.confirm("c-same", holdId);

        assertTrue(first.isConfirmed());
        assertEquals(first.booking().orElseThrow().bookingId(), second.booking().orElseThrow().bookingId());
        assertEquals(9, engine.remaining("EVT1"));
    }

    @Test
    void rejectsQuantityAboveMax() {
        HoldResult result = engine.hold(new HoldRequest("r1", "EVT1", "u1", 7));
        assertEquals(RejectReason.INVALID_QUANTITY, result.rejectReason().orElseThrow());
        assertEquals(10, engine.remaining("EVT1"));
    }

    @Test
    void neverOversellsWhenFillingCapacity() {
        assertTrue(engine.hold(new HoldRequest("a", "EVT1", "u1", 6)).isHeld());
        assertTrue(engine.hold(new HoldRequest("b", "EVT1", "u2", 4)).isHeld());
        HoldResult over = engine.hold(new HoldRequest("c", "EVT1", "u3", 1));
        assertFalse(over.isHeld());
        assertEquals(0, engine.remaining("EVT1"));
    }
}
