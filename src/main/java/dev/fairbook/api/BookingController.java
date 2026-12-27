package dev.fairbook.api;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.fairbook.api.dto.CancelBookingRequest;
import dev.fairbook.api.dto.CancelResponse;
import dev.fairbook.engine.model.BookingStatus;
import dev.fairbook.engine.model.CancelResult;
import dev.fairbook.service.BookingService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping("/{bookingId}/cancel")
    public CancelResponse cancel(
            @PathVariable String bookingId, @Valid @RequestBody CancelBookingRequest body) {
        CancelResult result = bookingService.cancel(body.requestId(), bookingId);
        if (result.isCancelled()) {
            return new CancelResponse(result.requestId(), BookingStatus.CANCELLED.name(), null);
        }
        return new CancelResponse(
                result.requestId(),
                BookingStatus.REJECTED.name(),
                result.rejectReason().orElseThrow().name());
    }
}
