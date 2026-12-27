package dev.fairbook.service;

import java.time.Duration;

/** Tracks hold TTLs (Redis in prod, no-op in tests). */
public interface HoldTtlStore {

    void track(String holdId, Duration ttl);

    void clear(String holdId);
}
