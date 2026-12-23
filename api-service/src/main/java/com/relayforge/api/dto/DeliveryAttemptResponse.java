package com.relayforge.api.dto;

import com.relayforge.api.entity.DeliveryAttempt;
import com.relayforge.api.entity.DeliveryStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record DeliveryAttemptResponse(
        UUID id,
        UUID eventId,
        UUID endpointId,
        DeliveryStatus status,
        int attemptCount,
        Integer lastHttpStatus,
        String lastError,
        OffsetDateTime nextRetryAt,
        OffsetDateTime updatedAt
) {
    public static DeliveryAttemptResponse from(DeliveryAttempt attempt) {
        return new DeliveryAttemptResponse(
                attempt.getId(),
                attempt.getEvent().getId(),
                attempt.getEndpoint().getId(),
                attempt.getStatus(),
                attempt.getAttemptCount(),
                attempt.getLastHttpStatus(),
                attempt.getLastError(),
                attempt.getNextRetryAt(),
                attempt.getUpdatedAt()
        );
    }
}
