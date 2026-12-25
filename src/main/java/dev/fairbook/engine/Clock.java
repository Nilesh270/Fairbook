package dev.fairbook.engine;

import java.time.Instant;

/** Injectable time source so expiry and tests stay deterministic. */
public interface Clock {

    Instant now();
}
