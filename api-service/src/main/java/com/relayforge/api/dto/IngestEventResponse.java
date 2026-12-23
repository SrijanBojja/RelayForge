package com.relayforge.api.dto;

import java.util.List;
import java.util.UUID;

public record IngestEventResponse(
        UUID eventId,
        boolean duplicate,
        List<UUID> deliveryAttemptIds
) {
}
