package dev.fairbook.waitingroom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "fairbook.waiting-room.max-direct-concurrent=0",
        "fairbook.waiting-room.tick-ms=50",
        "fairbook.waiting-room.admit-per-tick=5"
})
class WaitingRoomIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WaitingRoom waitingRoom;

    @Test
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    void holdIsQueuedThenAdmitted() throws Exception {
        MvcResult queued = mockMvc.perform(post("/api/holds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "requestId": "queue-req-1",
                                  "eventId": "EVT-DEMO",
                                  "userId": "queue-user",
                                  "quantity": 1
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("QUEUED"))
                .andReturn();

        assertEquals("QUEUED", objectMapper.readTree(queued.getResponse().getContentAsString()).get("status").asText());
        assertTrue(waitingRoom.depth("EVT-DEMO") >= 0);

        // Wait until admit worker processes the queue.
        JsonNode status = null;
        for (int i = 0; i < 40; i++) {
            MvcResult poll = mockMvc.perform(get("/api/requests/queue-req-1"))
                    .andExpect(status().isOk())
                    .andReturn();
            status = objectMapper.readTree(poll.getResponse().getContentAsString());
            if ("HELD".equals(status.get("status").asText())
                    || "REJECTED".equals(status.get("status").asText())) {
                break;
            }
            Thread.sleep(100);
        }

        assertEquals("HELD", status.get("status").asText());
        assertTrue(status.get("holdId").asText().startsWith("hold-"));
    }
}
