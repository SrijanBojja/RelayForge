package com.relayforge.worker.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.UUID;

public record DeliveryMessage(
        UUID attemptId,
        UUID eventId,
        UUID endpointId,
        String targetUrl,
        String eventType,
        JsonNode payload
) {
}
