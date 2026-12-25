package dev.fairbook.engine;

/**
 * Per-event ticket counters. remaining = capacity - held - confirmed.
 * Not thread-safe; BookingEngine serializes access.
 */
final class EventInventory {

    private final int capacity;
    private int held;
    private int confirmed;

    EventInventory(int capacity) {
        this.capacity = capacity;
    }

    int capacity() {
        return capacity;
    }

    int held() {
        return held;
    }

    int confirmed() {
        return confirmed;
    }

    int remaining() {
        return capacity - held - confirmed;
    }

    boolean tryHold(int quantity) {
        if (quantity > remaining()) {
            return false;
        }
        held += quantity;
        return true;
    }

    void releaseHold(int quantity) {
        if (quantity > held) {
            throw new IllegalStateException("Cannot release more holds than held");
        }
        held -= quantity;
    }

    void confirmHold(int quantity) {
        if (quantity > held) {
            throw new IllegalStateException("Cannot confirm more than held");
        }
        held -= quantity;
        confirmed += quantity;
    }

    void releaseConfirmed(int quantity) {
        if (quantity > confirmed) {
            throw new IllegalStateException("Cannot release more than confirmed");
        }
        confirmed -= quantity;
    }
}
