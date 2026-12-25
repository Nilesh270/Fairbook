package dev.fairbook.engine.model;

import java.util.Objects;

/** On-sale event with a fixed ticket capacity. */
public final class Event {

    private final String id;
    private final String name;
    private final int capacity;

    public Event(String id, String name, int capacity) {
        this.id = requireNonBlank(id, "id");
        this.name = requireNonBlank(name, "name");
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be >= 1");
        }
        this.capacity = capacity;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public int capacity() {
        return capacity;
    }

    private static String requireNonBlank(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}
