package dev.fairbook.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class HoldExpiryWorker {

    private static final Logger log = LoggerFactory.getLogger(HoldExpiryWorker.class);

    private final BookingService bookingService;

    public HoldExpiryWorker(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @Scheduled(fixedDelayString = "${fairbook.expiry.fixed-delay-ms:5000}")
    public void expireHolds() {
        int expired = bookingService.expireDueHolds();
        if (expired > 0) {
            log.info("Expired {} hold(s)", expired);
        }
    }
}
