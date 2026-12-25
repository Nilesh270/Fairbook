package dev.fairbook.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import dev.fairbook.engine.model.CancelResult;
import dev.fairbook.engine.model.ConfirmResult;
import dev.fairbook.engine.model.Event;
import dev.fairbook.engine.model.HoldRequest;
import dev.fairbook.engine.model.HoldResult;

/**
 * Deterministic shadow simulation: same seed → same ops → engine matches reference.
 */
class BookingEngineSimulationTest {

    private static final String EVENT_ID = "SIM";
    private static final Duration HOLD_TTL = Duration.ofSeconds(30);
    private static final int MAX_QTY = 6;
    private static final int CAPACITY = 50;

    @Test
    @Timeout(value = 30, unit = TimeUnit.SECONDS)
    void randomOpsMatchReferenceForFixedSeeds() {
        long[] seeds = {1L, 42L, 99_001L, 2026_12_25L};
        for (long seed : seeds) {
            Report report = runShadow(seed, 8_000);
            assertEquals(0, report.mismatches, "seed=" + seed + " " + report.firstMismatch);
            assertTrue(report.holds > 0, "seed " + seed + " produced no holds");
        }
    }

    @Test
    @Timeout(value = 60, unit = TimeUnit.SECONDS)
    void soakUnderChurnMatchesReference() {
        long seed = 1_337L;
        Report report = runShadow(seed, 40_000);
        assertEquals(0, report.mismatches, report.firstMismatch);
        System.out.printf(
                Locale.ROOT,
                "Soak seed=%d ops=%d holds=%d confirms=%d cancels=%d expires=%d %.0f ops/s%n",
                seed,
                40_000,
                report.holds,
                report.confirms,
                report.cancels,
                report.expirePasses,
                report.opsPerSecond);
    }

    @Test
    @Timeout(value = 30, unit = TimeUnit.SECONDS)
    void sameSeedIsReplayable() {
        Report a = runShadow(55_555L, 5_000);
        Report b = runShadow(55_555L, 5_000);
        assertEquals(a.holds, b.holds);
        assertEquals(a.confirms, b.confirms);
        assertEquals(a.cancels, b.cancels);
        assertEquals(0, a.mismatches);
        assertEquals(0, b.mismatches);
    }

    private static Report runShadow(long seed, int operations) {
        FixedClock clock = new FixedClock(Instant.parse("2026-06-01T12:00:00Z"));
        BookingEngine engine = new BookingEngine(clock, HOLD_TTL, MAX_QTY);
        ReferenceBookingEngine reference = new ReferenceBookingEngine(clock, HOLD_TTL, MAX_QTY);
        engine.addEvent(new Event(EVENT_ID, "Sim Event", CAPACITY));
        reference.addEvent(new Event(EVENT_ID, "Sim Event", CAPACITY));

        Random random = new Random(seed);
        List<OpenHold> openHolds = new ArrayList<>();
        List<String> openBookings = new ArrayList<>();
        int nextReq = 0;
        int holds = 0;
        int confirms = 0;
        int cancels = 0;
        int expirePasses = 0;
        int mismatches = 0;
        String firstMismatch = null;

        long started = System.nanoTime();
        for (int i = 0; i < operations; i++) {
            int roll = random.nextInt(100);
            if (roll < 45) {
                String requestId = "h-" + nextReq++;
                int qty = 1 + random.nextInt(MAX_QTY);
                HoldRequest request = new HoldRequest(requestId, EVENT_ID, "user-" + (i % 20), qty);
                HoldResult actual = engine.hold(request);
                HoldResult expected = reference.hold(request);
                if (!sameHold(actual, expected)) {
                    mismatches++;
                    if (firstMismatch == null) {
                        firstMismatch = "hold " + requestId;
                    }
                } else if (actual.isHeld()) {
                    holds++;
                    openHolds.add(new OpenHold(actual.hold().orElseThrow().holdId(), requestId));
                }
            } else if (roll < 70 && !openHolds.isEmpty()) {
                OpenHold open = openHolds.get(random.nextInt(openHolds.size()));
                String requestId = "c-" + nextReq++;
                ConfirmResult actual = engine.confirm(requestId, open.holdId);
                ConfirmResult expected = reference.confirm(requestId, open.holdId);
                if (!sameConfirm(actual, expected)) {
                    mismatches++;
                    if (firstMismatch == null) {
                        firstMismatch = "confirm " + requestId;
                    }
                } else if (actual.isConfirmed()) {
                    confirms++;
                    openHolds.remove(open);
                    openBookings.add(actual.booking().orElseThrow().bookingId());
                }
            } else if (roll < 85 && !openBookings.isEmpty()) {
                String bookingId = openBookings.get(random.nextInt(openBookings.size()));
                String requestId = "x-" + nextReq++;
                CancelResult actual = engine.cancel(requestId, bookingId);
                CancelResult expected = reference.cancel(requestId, bookingId);
                if (actual.status() != expected.status()
                        || !actual.rejectReason().equals(expected.rejectReason())) {
                    mismatches++;
                    if (firstMismatch == null) {
                        firstMismatch = "cancel " + requestId;
                    }
                } else if (actual.isCancelled()) {
                    cancels++;
                    openBookings.remove(bookingId);
                }
            } else if (roll < 92) {
                clock.advanceSeconds(1 + random.nextInt(40));
                int a = engine.expireDueHolds();
                int e = reference.expireDueHolds();
                if (a != e) {
                    mismatches++;
                    if (firstMismatch == null) {
                        firstMismatch = "expire actual=" + a + " expected=" + e;
                    }
                }
                expirePasses++;
                openHolds.removeIf(h -> engine.hold(h.holdId)
                        .map(hold -> hold.status().name().equals("EXPIRED"))
                        .orElse(true));
            } else if (nextReq > 0) {
                // idempotent replay of a prior hold request id
                String requestId = "h-" + random.nextInt(Math.min(nextReq, 500));
                HoldRequest request = new HoldRequest(requestId, EVENT_ID, "user-replay", 1);
                HoldResult actual = engine.hold(request);
                HoldResult expected = reference.hold(request);
                if (!sameHold(actual, expected)) {
                    mismatches++;
                    if (firstMismatch == null) {
                        firstMismatch = "replay " + requestId;
                    }
                }
            }

            if (engine.remaining(EVENT_ID) != reference.remaining(EVENT_ID)) {
                mismatches++;
                if (firstMismatch == null) {
                    firstMismatch = "remaining drift at op " + i;
                }
            }
        }

        double opsPerSecond = operations / Math.max((System.nanoTime() - started) / 1_000_000_000.0, 1e-9);
        return new Report(holds, confirms, cancels, expirePasses, mismatches, firstMismatch, opsPerSecond);
    }

    private static boolean sameHold(HoldResult actual, HoldResult expected) {
        if (actual.status() != expected.status()) {
            return false;
        }
        if (actual.isHeld()) {
            return actual.hold().orElseThrow().quantity() == expected.hold().orElseThrow().quantity();
        }
        return actual.rejectReason().equals(expected.rejectReason());
    }

    private static boolean sameConfirm(ConfirmResult actual, ConfirmResult expected) {
        if (actual.status() != expected.status()) {
            return false;
        }
        if (actual.isConfirmed()) {
            return actual.booking().orElseThrow().quantity()
                    == expected.booking().orElseThrow().quantity();
        }
        return actual.rejectReason().equals(expected.rejectReason());
    }

    private record OpenHold(String holdId, String holdRequestId) {
    }

    private record Report(
            int holds,
            int confirms,
            int cancels,
            int expirePasses,
            int mismatches,
            String firstMismatch,
            double opsPerSecond) {
    }
}
