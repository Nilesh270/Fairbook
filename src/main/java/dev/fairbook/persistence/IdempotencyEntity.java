package dev.fairbook.persistence;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "idempotency_records")
public class IdempotencyEntity {

    @Id
    @Column(name = "request_id", length = 128)
    private String requestId;

    @Column(nullable = false, length = 32)
    private String operation;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(name = "reject_reason", length = 64)
    private String rejectReason;

    @Column(name = "hold_id", length = 128)
    private String holdId;

    @Column(name = "booking_id", length = 128)
    private String bookingId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected IdempotencyEntity() {
    }

    public IdempotencyEntity(
            String requestId,
            String operation,
            String status,
            String rejectReason,
            String holdId,
            String bookingId,
            Instant createdAt) {
        this.requestId = requestId;
        this.operation = operation;
        this.status = status;
        this.rejectReason = rejectReason;
        this.holdId = holdId;
        this.bookingId = bookingId;
        this.createdAt = createdAt;
    }

    public String getRequestId() {
        return requestId;
    }

    public String getOperation() {
        return operation;
    }

    public String getStatus() {
        return status;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public String getHoldId() {
        return holdId;
    }

    public String getBookingId() {
        return bookingId;
    }
}
