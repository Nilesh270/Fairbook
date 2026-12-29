package dev.fairbook.api;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.fairbook.api.dto.EventResponse;
import dev.fairbook.engine.model.Event;
import dev.fairbook.service.BookingService;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final BookingService bookingService;

    public EventController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @GetMapping
    public List<EventResponse> list() {
        return bookingService.listEvents().stream().map(this::toResponse).toList();
    }

    @GetMapping("/{eventId}")
    public EventResponse get(@PathVariable String eventId) {
        Event event = bookingService.requireEvent(eventId);
        return toResponse(event);
    }

    private EventResponse toResponse(Event event) {
        return new EventResponse(
                event.id(),
                event.name(),
                event.capacity(),
                bookingService.remaining(event.id()),
                bookingService.queueDepth(event.id()));
    }
}
