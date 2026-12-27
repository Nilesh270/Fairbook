package dev.fairbook.persistence;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "holds")
public class HoldEntity {

    @Id
    @Column(name = "hold_id", length = 128)
    private String holdId;

    @Column(name = "request_id", nullable = false, unique = true, length = 128)
    private String requestId;

    @Column(name = "event_id", nullable = false, length = 64)
    private String eventId;

    @Column(name = "user_id", nullable = false, length = 128)
    private String userId;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(nullable = false, length = 32)
    private String status;

    protected HoldEntity() {
    }

    public HoldEntity(
            String holdId,
            String requestId,
            String eventId,
            String userId,
            int quantity,
            Instant expiresAt,
            String status) {
        this.holdId = holdId;
        this.requestId = requestId;
        this.eventId = eventId;
        this.userId = userId;
        this.quantity = quantity;
        this.expiresAt = expiresAt;
        this.status = status;
    }

    public String getHoldId() {
        return holdId;
    }

    public String getRequestId() {
        return requestId;
    }

    public String getEventId() {
        return eventId;
    }

    public String getUserId() {
        return userId;
    }

    public int getQuantity() {
        return quantity;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
