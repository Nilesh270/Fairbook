package dev.fairbook.engine;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import dev.fairbook.engine.model.Booking;
import dev.fairbook.engine.model.BookingStatus;
import dev.fairbook.engine.model.CancelResult;
import dev.fairbook.engine.model.ConfirmResult;
import dev.fairbook.engine.model.Event;
import dev.fairbook.engine.model.Hold;
import dev.fairbook.engine.model.HoldRequest;
import dev.fairbook.engine.model.HoldResult;
import dev.fairbook.engine.model.RejectReason;

/**
 * Slow, obvious booking engine used only in tests as an oracle.
 * Tracks held/confirmed counts as plain ints — easy to audit.
 */
final class ReferenceBookingEngine {

    private final Clock clock;
    private final Duration holdTtl;
    private final int maxTicketsPerHold;
    private final Map<String, Event> events = new LinkedHashMap<>();
    private final Map<String, Integer> capacity = new HashMap<>();
    private final Map<String, Integer> held = new HashMap<>();
    private final Map<String, Integer> confirmed = new HashMap<>();
    private final Map<String, Hold> holdsById = new HashMap<>();
    private final Map<String, Booking> bookingsById = new HashMap<>();
    private final Map<String, HoldResult> holdResults = new HashMap<>();
    private final Map<String, ConfirmResult> confirmResults = new HashMap<>();
    private final Map<String, CancelResult> cancelResults = new HashMap<>();

    ReferenceBookingEngine(Clock clock, Duration holdTtl, int maxTicketsPerHold) {
        this.clock = Objects.requireNonNull(clock);
        this.holdTtl = Objects.requireNonNull(holdTtl);
        this.maxTicketsPerHold = maxTicketsPerHold;
    }

    void addEvent(Event event) {
        events.put(event.id(), event);
        capacity.put(event.id(), event.capacity());
        held.put(event.id(), 0);
        confirmed.put(event.id(), 0);
    }

    int remaining(String eventId) {
        return capacity.get(eventId) - held.get(eventId) - confirmed.get(eventId);
    }

    HoldResult hold(HoldRequest request) {
        HoldResult prior = holdResults.get(request.requestId());
        if (prior != null) {
            return prior;
        }
        if (request.quantity() > maxTicketsPerHold) {
            return storeHold(HoldResult.rejected(request.requestId(), RejectReason.INVALID_QUANTITY));
        }
        if (!events.containsKey(request.eventId())) {
            return storeHold(HoldResult.rejected(request.requestId(), RejectReason.UNKNOWN_EVENT));
        }
        if (request.quantity() > remaining(request.eventId())) {
            return storeHold(HoldResult.rejected(request.requestId(), RejectReason.INSUFFICIENT_CAPACITY));
        }
        held.put(request.eventId(), held.get(request.eventId()) + request.quantity());
        Hold hold = new Hold(
                "hold-" + request.requestId(),
                request.requestId(),
                request.eventId(),
                request.userId(),
                request.quantity(),
                clock.now().plus(holdTtl),
                BookingStatus.HELD);
        holdsById.put(hold.holdId(), hold);
        return storeHold(HoldResult.held(hold));
    }

    ConfirmResult confirm(String requestId, String holdId) {
        ConfirmResult prior = confirmResults.get(requestId);
        if (prior != null) {
            return prior;
        }
        expireDueHolds();
        Hold hold = holdsById.get(holdId);
        if (hold == null) {
            return storeConfirm(ConfirmResult.rejected(requestId, RejectReason.UNKNOWN_HOLD));
        }
        if (hold.status() == BookingStatus.EXPIRED) {
            return storeConfirm(ConfirmResult.rejected(requestId, RejectReason.HOLD_EXPIRED));
        }
        if (hold.status() != BookingStatus.HELD) {
            return storeConfirm(ConfirmResult.rejected(requestId, RejectReason.HOLD_NOT_ACTIVE));
        }
        if (!hold.expiresAt().isAfter(clock.now())) {
            expireHold(hold);
            return storeConfirm(ConfirmResult.rejected(requestId, RejectReason.HOLD_EXPIRED));
        }
        held.put(hold.eventId(), held.get(hold.eventId()) - hold.quantity());
        confirmed.put(hold.eventId(), confirmed.get(hold.eventId()) + hold.quantity());
        holdsById.put(holdId, hold.withStatus(BookingStatus.CONFIRMED));
        Booking booking = new Booking(
                "book-" + requestId,
                holdId,
                requestId,
                hold.eventId(),
                hold.userId(),
                hold.quantity(),
                BookingStatus.CONFIRMED);
        bookingsById.put(booking.bookingId(), booking);
        return storeConfirm(ConfirmResult.confirmed(requestId, booking));
    }

    CancelResult cancel(String requestId, String bookingId) {
        CancelResult prior = cancelResults.get(requestId);
        if (prior != null) {
            return prior;
        }
        Booking booking = bookingsById.get(bookingId);
        if (booking == null) {
            return storeCancel(CancelResult.rejected(requestId, RejectReason.UNKNOWN_BOOKING));
        }
        if (booking.status() == BookingStatus.CANCELLED) {
            return storeCancel(CancelResult.rejected(requestId, RejectReason.ALREADY_CANCELLED));
        }
        if (booking.status() != BookingStatus.CONFIRMED) {
            return storeCancel(CancelResult.rejected(requestId, RejectReason.BOOKING_NOT_CONFIRMED));
        }
        confirmed.put(booking.eventId(), confirmed.get(booking.eventId()) - booking.quantity());
        bookingsById.put(bookingId, booking.withStatus(BookingStatus.CANCELLED));
        return storeCancel(CancelResult.cancelled(requestId));
    }

    int expireDueHolds() {
        List<Hold> due = new ArrayList<>();
        for (Hold hold : holdsById.values()) {
            if (hold.status() == BookingStatus.HELD && !hold.expiresAt().isAfter(clock.now())) {
                due.add(hold);
            }
        }
        for (Hold hold : due) {
            expireHold(hold);
        }
        return due.size();
    }

    private void expireHold(Hold hold) {
        if (hold.status() != BookingStatus.HELD) {
            return;
        }
        held.put(hold.eventId(), held.get(hold.eventId()) - hold.quantity());
        holdsById.put(hold.holdId(), hold.withStatus(BookingStatus.EXPIRED));
    }

    private HoldResult storeHold(HoldResult result) {
        holdResults.put(result.requestId(), result);
        return result;
    }

    private ConfirmResult storeConfirm(ConfirmResult result) {
        confirmResults.put(result.requestId(), result);
        return result;
    }

    private CancelResult storeCancel(CancelResult result) {
        cancelResults.put(result.requestId(), result);
        return result;
    }
}
