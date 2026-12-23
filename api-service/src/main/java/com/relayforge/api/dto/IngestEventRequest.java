package com.relayforge.api.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record IngestEventRequest(
        @NotBlank(message = "tenantId is required")
        String tenantId,

        @NotBlank(message = "idempotencyKey is required")
        String idempotencyKey,

        @NotBlank(message = "eventType is required")
        String eventType,

        @NotNull(message = "payload is required")
        JsonNode payload
) {
}
