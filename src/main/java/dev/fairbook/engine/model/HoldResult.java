package dev.fairbook.engine.model;

import java.util.Objects;
import java.util.Optional;

public final class HoldResult {

    private final String requestId;
    private final BookingStatus status;
    private final Hold hold;
    private final RejectReason rejectReason;

    private HoldResult(String requestId, BookingStatus status, Hold hold, RejectReason rejectReason) {
        this.requestId = Objects.requireNonNull(requestId);
        this.status = Objects.requireNonNull(status);
        this.hold = hold;
        this.rejectReason = rejectReason;
    }

    public static HoldResult held(Hold hold) {
        return new HoldResult(hold.requestId(), BookingStatus.HELD, hold, null);
    }

    public static HoldResult rejected(String requestId, RejectReason reason) {
        return new HoldResult(requestId, BookingStatus.REJECTED, null, Objects.requireNonNull(reason));
    }

    public static HoldResult queued(String requestId) {
        return new HoldResult(requestId, BookingStatus.QUEUED, null, null);
    }

    public String requestId() {
        return requestId;
    }

    public BookingStatus status() {
        return status;
    }

    public boolean isHeld() {
        return status == BookingStatus.HELD;
    }

    public boolean isQueued() {
        return status == BookingStatus.QUEUED;
    }

    public Optional<Hold> hold() {
        return Optional.ofNullable(hold);
    }

    public Optional<RejectReason> rejectReason() {
        return Optional.ofNullable(rejectReason);
    }
}
