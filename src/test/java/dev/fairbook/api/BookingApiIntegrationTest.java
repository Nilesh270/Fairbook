package dev.fairbook.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BookingApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void holdConfirmCancelFlowAndIdempotentReplay() throws Exception {
        mockMvc.perform(get("/api/events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("EVT-DEMO"));

        MvcResult holdResult = mockMvc.perform(post("/api/holds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "requestId": "req-hold-1",
                                  "eventId": "EVT-DEMO",
                                  "userId": "user-1",
                                  "quantity": 2
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("HELD"))
                .andReturn();

        JsonNode holdJson = objectMapper.readTree(holdResult.getResponse().getContentAsString());
        String holdId = holdJson.get("holdId").asText();

        mockMvc.perform(post("/api/holds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "requestId": "req-hold-1",
                                  "eventId": "EVT-DEMO",
                                  "userId": "user-1",
                                  "quantity": 2
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.holdId").value(holdId));

        MvcResult confirmResult = mockMvc.perform(post("/api/holds/" + holdId + "/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "requestId": "req-confirm-1" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andReturn();

        String bookingId = objectMapper
                .readTree(confirmResult.getResponse().getContentAsString())
                .get("bookingId")
                .asText();

        mockMvc.perform(post("/api/bookings/" + bookingId + "/cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "requestId": "req-cancel-1" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        mockMvc.perform(get("/api/events/EVT-DEMO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remaining").value(100));
    }
}
