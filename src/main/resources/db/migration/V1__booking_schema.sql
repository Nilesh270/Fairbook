CREATE TABLE events (
    id          VARCHAR(64) PRIMARY KEY,
    name        VARCHAR(255) NOT NULL,
    capacity    INTEGER NOT NULL CHECK (capacity >= 1)
);

CREATE TABLE holds (
    hold_id     VARCHAR(128) PRIMARY KEY,
    request_id  VARCHAR(128) NOT NULL UNIQUE,
    event_id    VARCHAR(64) NOT NULL REFERENCES events (id),
    user_id     VARCHAR(128) NOT NULL,
    quantity    INTEGER NOT NULL CHECK (quantity >= 1),
    expires_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    status      VARCHAR(32) NOT NULL
);

CREATE TABLE bookings (
    booking_id  VARCHAR(128) PRIMARY KEY,
    hold_id     VARCHAR(128) NOT NULL REFERENCES holds (hold_id),
    request_id  VARCHAR(128) NOT NULL UNIQUE,
    event_id    VARCHAR(64) NOT NULL REFERENCES events (id),
    user_id     VARCHAR(128) NOT NULL,
    quantity    INTEGER NOT NULL CHECK (quantity >= 1),
    status      VARCHAR(32) NOT NULL
);

CREATE TABLE idempotency_records (
    request_id      VARCHAR(128) PRIMARY KEY,
    operation       VARCHAR(32) NOT NULL,
    status          VARCHAR(32) NOT NULL,
    reject_reason   VARCHAR(64),
    hold_id         VARCHAR(128),
    booking_id      VARCHAR(128),
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_holds_status_expires ON holds (status, expires_at);
CREATE INDEX idx_bookings_event ON bookings (event_id);
