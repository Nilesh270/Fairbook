package dev.fairbook.api;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.fairbook.api.dto.ConfirmHoldRequest;
import dev.fairbook.api.dto.ConfirmResponse;
import dev.fairbook.api.dto.CreateHoldRequest;
import dev.fairbook.api.dto.HoldResponse;
import dev.fairbook.engine.model.BookingStatus;
import dev.fairbook.engine.model.ConfirmResult;
import dev.fairbook.engine.model.Hold;
import dev.fairbook.engine.model.HoldRequest;
import dev.fairbook.engine.model.HoldResult;
import dev.fairbook.service.BookingService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/holds")
public class HoldController {

    private final BookingService bookingService;

    public HoldController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HoldResponse create(@Valid @RequestBody CreateHoldRequest body) {
        HoldResult result = bookingService.requestHold(
                new HoldRequest(body.requestId(), body.eventId(), body.userId(), body.quantity()));
        return toHoldResponse(result);
    }

    @GetMapping("/{holdId}")
    public HoldResponse get(@PathVariable String holdId) {
        Hold hold = bookingService.requireHold(holdId);
        return new HoldResponse(
                hold.requestId(),
                hold.status().name(),
                hold.holdId(),
                hold.eventId(),
                hold.userId(),
                hold.quantity(),
                hold.expiresAt(),
                null);
    }

    @PostMapping("/{holdId}/confirm")
    public ConfirmResponse confirm(
            @PathVariable String holdId, @Valid @RequestBody ConfirmHoldRequest body) {
        ConfirmResult result = bookingService.confirm(body.requestId(), holdId);
        return toConfirmResponse(result);
    }

    private static HoldResponse toHoldResponse(HoldResult result) {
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

    private static ConfirmResponse toConfirmResponse(ConfirmResult result) {
        if (result.isConfirmed()) {
            var booking = result.booking().orElseThrow();
            return new ConfirmResponse(
                    result.requestId(),
                    BookingStatus.CONFIRMED.name(),
                    booking.bookingId(),
                    booking.holdId(),
                    booking.eventId(),
                    booking.quantity(),
                    null);
        }
        return new ConfirmResponse(
                result.requestId(),
                BookingStatus.REJECTED.name(),
                null,
                null,
                null,
                null,
                result.rejectReason().orElseThrow().name());
    }
}
