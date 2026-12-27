package dev.fairbook.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import dev.fairbook.engine.BookingEngine;
import dev.fairbook.engine.model.HoldRequest;
import dev.fairbook.persistence.BookingJpaRepository;

@SpringBootTest
@ActiveProfiles("test")
class BookingPersistenceIntegrationTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private BookingEngine bookingEngine;

    @Autowired
    private BookingJpaRepository bookingJpaRepository;

    @Autowired
    private BookingEngineLoader loader;

    @Test
    void confirmedBookingSurvivesRehydrate() {
        var held = bookingService.hold(new HoldRequest("persist-h1", "EVT-DEMO", "u1", 3));
        assertTrue(held.isHeld());
        var confirmed = bookingService.confirm("persist-c1", held.hold().orElseThrow().holdId());
        assertTrue(confirmed.isConfirmed());
        String bookingId = confirmed.booking().orElseThrow().bookingId();
        assertTrue(bookingJpaRepository.findById(bookingId).isPresent());

        // Simulate process restart: rebuild engine from DB.
        loader.run(null);

        assertTrue(bookingEngine.booking(bookingId).isPresent());
        long confirmedTickets = bookingJpaRepository.findByStatus("CONFIRMED").stream()
                .mapToInt(b -> b.getQuantity())
                .sum();
        assertEquals(100 - confirmedTickets, bookingEngine.remaining("EVT-DEMO"));
    }
}
