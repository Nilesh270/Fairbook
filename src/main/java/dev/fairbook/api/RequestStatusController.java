package dev.fairbook.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.fairbook.api.dto.HoldResponse;
import dev.fairbook.engine.model.BookingStatus;
import dev.fairbook.engine.model.Hold;
import dev.fairbook.engine.model.HoldResult;
import dev.fairbook.service.BookingService;

@RestController
@RequestMapping("/api/requests")
public class RequestStatusController {

    private final BookingService bookingService;

    public RequestStatusController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @GetMapping("/{requestId}")
    public HoldResponse status(@PathVariable String requestId) {
        HoldResult result = bookingService
                .lookupHoldRequest(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown request: " + requestId));
        return toResponse(result);
    }

    private static HoldResponse toResponse(HoldResult result) {
        if (result.isHeld()) {
            Hold hold = result.hold().orElseThrow();
            return new HoldResponse(
                    result.requestId(),
                    BookingStatus.HELD.name(),
                    hold.holdId(),
                    hold.eventId(),
                    hold.userId(),
                    hold.quantity(),
                    hold.expiresAt(),
                    null);
        }
        if (result.isQueued()) {
            return new HoldResponse(
                    result.requestId(),
                    BookingStatus.QUEUED.name(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
        }
        return new HoldResponse(
                result.requestId(),
                BookingStatus.REJECTED.name(),
                null,
                null,
                null,
                null,
                null,
                result.rejectReason().orElseThrow().name());
    }
}
