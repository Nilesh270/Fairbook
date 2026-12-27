package dev.fairbook.engine;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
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
 * In-memory event ticket booking engine (Phase 1).
 *
 * <p>Guarantees (single-threaded caller):
 * <ul>
 *   <li>Never oversells capacity (held + confirmed &lt;= capacity)</li>
 *   <li>Hold is all-or-nothing for the requested quantity</li>
 *   <li>Same requestId always returns the stored outcome</li>
 *   <li>Time comes from {@link Clock} — never the system clock directly</li>
 * </ul>
 *
 * <p>Not thread-safe. Waiting room / Kafka come in later phases.
 */
public final class BookingEngine {

    public static final int DEFAULT_MAX_TICKETS_PER_HOLD = 6;
    public static final Duration DEFAULT_HOLD_TTL = Duration.ofMinutes(3);

    private final Clock clock;
    private final Duration holdTtl;
    private final int maxTicketsPerHold;
    private final Map<String, Event> events = new LinkedHashMap<>();
    private final Map<String, EventInventory> inventories = new HashMap<>();
    private final Map<String, Hold> holdsById = new HashMap<>();
    private final Map<String, Booking> bookingsById = new HashMap<>();

    private final Map<String, HoldResult> holdResultsByRequestId = new HashMap<>();
    private final Map<String, ConfirmResult> confirmResultsByRequestId = new HashMap<>();
    private final Map<String, CancelResult> cancelResultsByRequestId = new HashMap<>();

    public BookingEngine(Clock clock) {
        this(clock, DEFAULT_HOLD_TTL, DEFAULT_MAX_TICKETS_PER_HOLD);
    }

    public BookingEngine(Clock clock, Duration holdTtl, int maxTicketsPerHold) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.holdTtl = Objects.requireNonNull(holdTtl, "holdTtl");
        if (holdTtl.isNegative() || holdTtl.isZero()) {
            throw new IllegalArgumentException("holdTtl must be positive");
        }
        if (maxTicketsPerHold < 1) {
            throw new IllegalArgumentException("maxTicketsPerHold must be >= 1");
        }
        this.maxTicketsPerHold = maxTicketsPerHold;
    }

    public void addEvent(Event event) {
        Objects.requireNonNull(event, "event");
        if (events.containsKey(event.id())) {
            throw new IllegalArgumentException("Event already registered: " + event.id());
        }
        events.put(event.id(), event);
        inventories.put(event.id(), new EventInventory(event.capacity()));
    }

    public Optional<Event> event(String eventId) {
        return Optional.ofNullable(events.get(eventId));
    }

    public int remaining(String eventId) {
        EventInventory inventory = inventories.get(eventId);
        if (inventory == null) {
            throw new IllegalArgumentException("Unknown event: " + eventId);
        }
        return inventory.remaining();
    }

    public HoldResult hold(HoldRequest request) {
        Objects.requireNonNull(request, "request");

        HoldResult prior = holdResultsByRequestId.get(request.requestId());
        if (prior != null) {
            return prior;
        }

        if (request.quantity() > maxTicketsPerHold) {
            return storeHold(HoldResult.rejected(request.requestId(), RejectReason.INVALID_QUANTITY));
        }

        Event event = events.get(request.eventId());
        if (event == null) {
            return storeHold(HoldResult.rejected(request.requestId(), RejectReason.UNKNOWN_EVENT));
        }

        EventInventory inventory = inventories.get(event.id());
        if (!inventory.tryHold(request.quantity())) {
            return storeHold(HoldResult.rejected(request.requestId(), RejectReason.INSUFFICIENT_CAPACITY));
        }

        // Deterministic id from requestId so shadow/reference engines can align.
        String holdId = "hold-" + request.requestId();
        Hold hold = new Hold(
                holdId,
                request.requestId(),
                event.id(),
                request.userId(),
                request.quantity(),
                clock.now().plus(holdTtl),
                BookingStatus.HELD);
        holdsById.put(holdId, hold);
        return storeHold(HoldResult.held(hold));
    }

    public ConfirmResult confirm(String requestId, String holdId) {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(holdId, "holdId");
        requireNonBlank(requestId, "requestId");
        requireNonBlank(holdId, "holdId");

        ConfirmResult prior = confirmResultsByRequestId.get(requestId);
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

        EventInventory inventory = inventories.get(hold.eventId());
        inventory.confirmHold(hold.quantity());

        Hold confirmedHold = hold.withStatus(BookingStatus.CONFIRMED);
        holdsById.put(holdId, confirmedHold);

        String bookingId = "book-" + requestId;
        Booking booking = new Booking(
                bookingId,
                holdId,
                requestId,
                hold.eventId(),
                hold.userId(),
                hold.quantity(),
                BookingStatus.CONFIRMED);
        bookingsById.put(bookingId, booking);
        return storeConfirm(ConfirmResult.confirmed(requestId, booking));
    }

    public CancelResult cancel(String requestId, String bookingId) {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(bookingId, "bookingId");
        requireNonBlank(requestId, "requestId");
        requireNonBlank(bookingId, "bookingId");

        CancelResult prior = cancelResultsByRequestId.get(requestId);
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

        EventInventory inventory = inventories.get(booking.eventId());
        inventory.releaseConfirmed(booking.quantity());
        bookingsById.put(bookingId, booking.withStatus(BookingStatus.CANCELLED));
        return storeCancel(CancelResult.cancelled(requestId));
    }

    /**
     * Expires all holds whose TTL has passed at the engine clock.
     *
     * @return number of holds expired
     */
    public int expireDueHolds() {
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

    public Optional<Hold> hold(String holdId) {
        return Optional.ofNullable(holdsById.get(holdId));
    }

    public Optional<Booking> booking(String bookingId) {
        return Optional.ofNullable(bookingsById.get(bookingId));
    }

    public Optional<HoldResult> holdResultFor(String requestId) {
        return Optional.ofNullable(holdResultsByRequestId.get(requestId));
    }

    public Optional<ConfirmResult> confirmResultFor(String requestId) {
        return Optional.ofNullable(confirmResultsByRequestId.get(requestId));
    }

    /**
     * Rebuilds in-memory state from durable storage after restart.
     * Caller must pass only durable facts (no double application).
     */
    public void rehydrate(
            List<Event> durableEvents,
            List<Hold> durableHolds,
            List<Booking> durableBookings,
            List<HoldResult> durableHoldResults,
            List<ConfirmResult> durableConfirmResults,
            List<CancelResult> durableCancelResults) {
        events.clear();
        inventories.clear();
        holdsById.clear();
        bookingsById.clear();
        holdResultsByRequestId.clear();
        confirmResultsByRequestId.clear();
        cancelResultsByRequestId.clear();

        for (Event event : durableEvents) {
            events.put(event.id(), event);
            inventories.put(event.id(), new EventInventory(event.capacity()));
        }
        for (Hold hold : durableHolds) {
            holdsById.put(hold.holdId(), hold);
            if (hold.status() == BookingStatus.HELD) {
                inventories.get(hold.eventId()).tryHold(hold.quantity());
            }
        }
        for (Booking booking : durableBookings) {
            bookingsById.put(booking.bookingId(), booking);
            if (booking.status() == BookingStatus.CONFIRMED) {
                EventInventory inventory = inventories.get(booking.eventId());
                // Confirmed tickets are not in "held"; bump confirmed directly.
                if (!inventory.tryHold(booking.quantity())) {
                    throw new IllegalStateException("Corrupt booking inventory for " + booking.bookingId());
                }
                inventory.confirmHold(booking.quantity());
            }
        }
        for (HoldResult result : durableHoldResults) {
            holdResultsByRequestId.put(result.requestId(), result);
        }
        for (ConfirmResult result : durableConfirmResults) {
            confirmResultsByRequestId.put(result.requestId(), result);
        }
        for (CancelResult result : durableCancelResults) {
            cancelResultsByRequestId.put(result.requestId(), result);
        }
    }

    private void expireHold(Hold hold) {
        if (hold.status() != BookingStatus.HELD) {
            return;
        }
        EventInventory inventory = inventories.get(hold.eventId());
        inventory.releaseHold(hold.quantity());
        holdsById.put(hold.holdId(), hold.withStatus(BookingStatus.EXPIRED));
    }

    private HoldResult storeHold(HoldResult result) {
        holdResultsByRequestId.put(result.requestId(), result);
        return result;
    }

    private ConfirmResult storeConfirm(ConfirmResult result) {
        confirmResultsByRequestId.put(result.requestId(), result);
        return result;
    }

    private CancelResult storeCancel(CancelResult result) {
        cancelResultsByRequestId.put(result.requestId(), result);
        return result;
    }

    private static void requireNonBlank(String value, String field) {
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
    }
}
