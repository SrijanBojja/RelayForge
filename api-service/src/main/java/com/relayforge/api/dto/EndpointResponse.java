package com.relayforge.api.dto;

import com.relayforge.api.entity.WebhookEndpoint;

import java.time.OffsetDateTime;
import java.util.UUID;

public record EndpointResponse(
        UUID id,
        String tenantId,
        String targetUrl,
        String signingSecret,
        boolean active,
        OffsetDateTime createdAt
) {
    public static EndpointResponse from(WebhookEndpoint endpoint) {
        return new EndpointResponse(
                endpoint.getId(),
                endpoint.getTenantId(),
                endpoint.getTargetUrl(),
                endpoint.getSigningSecret(),
                endpoint.isActive(),
                endpoint.getCreatedAt()
        );
    }
}
