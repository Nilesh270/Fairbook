package dev.fairbook.engine.model;

import java.util.Objects;
import java.util.Optional;

public final class ConfirmResult {

    private final String requestId;
    private final BookingStatus status;
    private final Booking booking;
    private final RejectReason rejectReason;

    private ConfirmResult(
            String requestId, BookingStatus status, Booking booking, RejectReason rejectReason) {
        this.requestId = Objects.requireNonNull(requestId);
        this.status = Objects.requireNonNull(status);
        this.booking = booking;
        this.rejectReason = rejectReason;
    }

    public static ConfirmResult confirmed(String requestId, Booking booking) {
        return new ConfirmResult(requestId, BookingStatus.CONFIRMED, booking, null);
    }

    public static ConfirmResult rejected(String requestId, RejectReason reason) {
        return new ConfirmResult(requestId, BookingStatus.REJECTED, null, Objects.requireNonNull(reason));
    }

    public String requestId() {
        return requestId;
    }

    public BookingStatus status() {
        return status;
    }

    public boolean isConfirmed() {
        return status == BookingStatus.CONFIRMED;
    }

    public Optional<Booking> booking() {
        return Optional.ofNullable(booking);
    }

    public Optional<RejectReason> rejectReason() {
        return Optional.ofNullable(rejectReason);
    }
}
