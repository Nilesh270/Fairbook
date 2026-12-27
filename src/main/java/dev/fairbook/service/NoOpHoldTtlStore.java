package dev.fairbook.service;

import java.time.Duration;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("test")
public class NoOpHoldTtlStore implements HoldTtlStore {

    @Override
    public void track(String holdId, Duration ttl) {
        // Tests rely on DB expires_at + scheduled/manual expire.
    }

    @Override
    public void clear(String holdId) {
    }
}
