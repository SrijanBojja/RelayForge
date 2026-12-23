package com.relayforge.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.URL;

public record CreateEndpointRequest(
        @NotBlank(message = "tenantId is required")
        String tenantId,

        @NotBlank(message = "targetUrl is required")
        @URL(message = "targetUrl must be a valid URL")
        @Pattern(regexp = "^https?://.+", message = "targetUrl must start with http:// or https://")
        String targetUrl,

        String signingSecret
) {
}
