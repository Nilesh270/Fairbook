package dev.fairbook.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class WaitingRoomAdmitWorker {

    private static final Logger log = LoggerFactory.getLogger(WaitingRoomAdmitWorker.class);

    private final BookingService bookingService;
    private final int admitPerTick;
    private final boolean enabled;

    public WaitingRoomAdmitWorker(
            BookingService bookingService,
            @Value("${fairbook.waiting-room.enabled:true}") boolean enabled,
            @Value("${fairbook.waiting-room.admit-per-tick:5}") int admitPerTick) {
        this.bookingService = bookingService;
        this.enabled = enabled;
        this.admitPerTick = admitPerTick;
    }

    @Scheduled(fixedDelayString = "${fairbook.waiting-room.tick-ms:200}")
    public void admit() {
        if (!enabled) {
            return;
        }
        for (String eventId : bookingService.eventsWithQueue()) {
            int admitted = bookingService.admitQueued(eventId, admitPerTick);
            if (admitted > 0) {
                log.debug("Admitted {} queued hold(s) for event {}", admitted, eventId);
            }
        }
    }
}
