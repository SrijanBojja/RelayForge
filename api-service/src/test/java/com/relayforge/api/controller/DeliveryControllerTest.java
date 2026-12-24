package com.relayforge.api.controller;

import com.relayforge.api.dto.DeliveryAttemptResponse;
import com.relayforge.api.entity.DeliveryStatus;
import com.relayforge.api.exception.DeliveryReplayConflictException;
import com.relayforge.api.exception.ResourceNotFoundException;
import com.relayforge.api.service.DeliveryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DeliveryController.class)
class DeliveryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DeliveryService deliveryService;

    @Test
    void listsDlqDeliveries() throws Exception {
        UUID id = UUID.randomUUID();
        DeliveryAttemptResponse item = new DeliveryAttemptResponse(
                id, UUID.randomUUID(), UUID.randomUUID(),
                DeliveryStatus.DLQ, 3, 502, "Non-2xx HTTP status: 502", null, OffsetDateTime.now()
        );
        when(deliveryService.listDeliveryAttempts(DeliveryStatus.DLQ, 0, 20))
                .thenReturn(new PageImpl<>(List.of(item)));

        mockMvc.perform(get("/api/v1/deliveries").param("status", "DLQ"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id.toString()))
                .andExpect(jsonPath("$.content[0].status").value("DLQ"));
    }

    @Test
    void replaysDlqDeliveryAndReturns202Accepted() throws Exception {
        UUID id = UUID.randomUUID();
        DeliveryAttemptResponse replayed = new DeliveryAttemptResponse(
                id, UUID.randomUUID(), UUID.randomUUID(),
                DeliveryStatus.PENDING, 0, null, null, null, OffsetDateTime.now()
        );
        when(deliveryService.replayDeliveryAttempt(id)).thenReturn(replayed);

        mockMvc.perform(post("/api/v1/deliveries/{id}/replay", id))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.attemptCount").value(0));
    }

    @Test
    void returns409ConflictWhenReplayNotInDlq() throws Exception {
        UUID id = UUID.randomUUID();
        when(deliveryService.replayDeliveryAttempt(id))
                .thenThrow(new DeliveryReplayConflictException("Delivery attempt " + id + " cannot be replayed"));

        mockMvc.perform(post("/api/v1/deliveries/{id}/replay", id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflict"));
    }

    @Test
    void returns404NotFoundWhenReplayTargetMissing() throws Exception {
        UUID id = UUID.randomUUID();
        when(deliveryService.replayDeliveryAttempt(id))
                .thenThrow(new ResourceNotFoundException("Delivery attempt not found: " + id));

        mockMvc.perform(post("/api/v1/deliveries/{id}/replay", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource Not Found"));
    }
}
