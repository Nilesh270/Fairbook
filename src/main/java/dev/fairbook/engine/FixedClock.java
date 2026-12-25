package dev.fairbook.engine;

import java.time.Instant;
import java.util.Objects;

/** Mutable clock for tests and simulation replay. */
public final class FixedClock implements Clock {

    private Instant now;

    public FixedClock(Instant now) {
        this.now = Objects.requireNonNull(now, "now");
    }

    @Override
    public Instant now() {
        return now;
    }

    public void set(Instant instant) {
        this.now = Objects.requireNonNull(instant, "instant");
    }

    public void advanceSeconds(long seconds) {
        this.now = now.plusSeconds(seconds);
    }
}
