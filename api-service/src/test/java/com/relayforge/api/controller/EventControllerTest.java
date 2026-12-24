package com.relayforge.api.controller;

import com.relayforge.api.dto.IngestEventResponse;
import com.relayforge.api.service.EventIngestionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EventController.class)
class EventControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EventIngestionService eventIngestionService;

    @Test
    void returns202AcceptedForNewEvent() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID attemptId = UUID.randomUUID();
        when(eventIngestionService.ingestEvent(any()))
                .thenReturn(new IngestEventResponse(eventId, false, List.of(attemptId)));

        mockMvc.perform(post("/api/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": "tenant-1",
                                  "idempotencyKey": "key-1",
                                  "eventType": "order.created",
                                  "payload": {"orderId": 1}
                                }
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.eventId").value(eventId.toString()))
                .andExpect(jsonPath("$.duplicate").value(false))
                .andExpect(jsonPath("$.deliveryAttemptIds[0]").value(attemptId.toString()));
    }

    @Test
    void returns200OkForDuplicateEvent() throws Exception {
        UUID existingEventId = UUID.randomUUID();
        when(eventIngestionService.ingestEvent(any()))
                .thenReturn(new IngestEventResponse(existingEventId, true, List.of()));

        mockMvc.perform(post("/api/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": "tenant-1",
                                  "idempotencyKey": "key-1",
                                  "eventType": "order.created",
                                  "payload": {"orderId": 1}
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId").value(existingEventId.toString()))
                .andExpect(jsonPath("$.duplicate").value(true))
                .andExpect(jsonPath("$.deliveryAttemptIds").isEmpty());
    }
}
