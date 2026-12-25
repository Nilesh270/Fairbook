package dev.fairbook.engine.model;

import java.util.Objects;
import java.util.Optional;

public final class CancelResult {

    private final String requestId;
    private final BookingStatus status;
    private final RejectReason rejectReason;

    private CancelResult(String requestId, BookingStatus status, RejectReason rejectReason) {
        this.requestId = Objects.requireNonNull(requestId);
        this.status = Objects.requireNonNull(status);
        this.rejectReason = rejectReason;
    }

    public static CancelResult cancelled(String requestId) {
        return new CancelResult(requestId, BookingStatus.CANCELLED, null);
    }

    public static CancelResult rejected(String requestId, RejectReason reason) {
        return new CancelResult(requestId, BookingStatus.REJECTED, Objects.requireNonNull(reason));
    }

    public String requestId() {
        return requestId;
    }

    public BookingStatus status() {
        return status;
    }

    public boolean isCancelled() {
        return status == BookingStatus.CANCELLED;
    }

    public Optional<RejectReason> rejectReason() {
        return Optional.ofNullable(rejectReason);
    }
}
