package dev.fairbook.service;

import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

@Component
public class BookingMetrics {

    private final Counter holdsHeld;
    private final Counter holdsRejected;
    private final Counter holdsQueued;
    private final Counter holdsOverload;
    private final Counter confirms;
    private final Counter cancels;

    public BookingMetrics(MeterRegistry registry) {
        this.holdsHeld = registry.counter("fairbook.holds", "result", "held");
        this.holdsRejected = registry.counter("fairbook.holds", "result", "rejected");
        this.holdsQueued = registry.counter("fairbook.holds", "result", "queued");
        this.holdsOverload = registry.counter("fairbook.holds", "result", "overload");
        this.confirms = registry.counter("fairbook.confirms");
        this.cancels = registry.counter("fairbook.cancels");
    }

    public void holdHeld() {
        holdsHeld.increment();
    }

    public void holdRejected() {
        holdsRejected.increment();
    }

    public void holdQueued() {
        holdsQueued.increment();
    }

    public void holdOverload() {
        holdsOverload.increment();
    }

    public void confirmed() {
        confirms.increment();
    }

    public void cancelled() {
        cancels.increment();
    }
}
