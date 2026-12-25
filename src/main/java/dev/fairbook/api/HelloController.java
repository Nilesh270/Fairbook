package dev.fairbook.api;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HelloController {

    private final String phase;

    public HelloController(@Value("${fairbook.info.phase}") String phase) {
        this.phase = phase;
    }

    @GetMapping("/api/hello")
    public Map<String, String> hello() {
        return Map.of(
                "service", "fairbook",
                "message", "Event ticket booking platform scaffold is running",
                "phase", phase);
    }
}
