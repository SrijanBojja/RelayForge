package com.relayforge.api.controller;

import com.relayforge.api.dto.IngestEventResponse;
import com.relayforge.api.exception.RateLimitExceededException;
import com.relayforge.api.service.EventIngestionService;
import com.relayforge.api.service.RedisRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EventController.class)
class EventControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EventIngestionService eventIngestionService;

    @MockitoBean
    private RedisRateLimiter redisRateLimiter;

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

    @Test
    void returns429TooManyRequestsWithRetryAfterWhenRateLimited() throws Exception {
        doThrow(new RateLimitExceededException("tenant-1", 60, 45L))
                .when(redisRateLimiter).checkLimit("tenant-1");

        mockMvc.perform(post("/api/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": "tenant-1",
                                  "idempotencyKey": "key-2",
                                  "eventType": "order.created",
                                  "payload": {"orderId": 2}
                                }
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "45"))
                .andExpect(jsonPath("$.title").value("Too Many Requests"))
                .andExpect(jsonPath("$.tenantId").value("tenant-1"))
                .andExpect(jsonPath("$.limit").value(60))
                .andExpect(jsonPath("$.retryAfterSeconds").value(45));

        verify(eventIngestionService, never()).ingestEvent(any());
    }
}
