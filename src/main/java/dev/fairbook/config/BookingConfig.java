package dev.fairbook.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import dev.fairbook.engine.BookingEngine;
import dev.fairbook.engine.Clock;

@Configuration
@EnableScheduling
public class BookingConfig {

    @Bean
    BookingEngine bookingEngine(
            Clock clock,
            @Value("${fairbook.hold-ttl}") Duration holdTtl,
            @Value("${fairbook.max-tickets-per-hold}") int maxTicketsPerHold) {
        return new BookingEngine(clock, holdTtl, maxTicketsPerHold);
    }
}
