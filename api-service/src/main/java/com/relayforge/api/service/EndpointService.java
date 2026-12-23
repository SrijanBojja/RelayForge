package com.relayforge.api.service;

import com.relayforge.api.dto.CreateEndpointRequest;
import com.relayforge.api.dto.EndpointResponse;
import com.relayforge.api.entity.WebhookEndpoint;
import com.relayforge.api.repository.WebhookEndpointRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
public class EndpointService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private final WebhookEndpointRepository endpointRepository;

    public EndpointService(WebhookEndpointRepository endpointRepository) {
        this.endpointRepository = endpointRepository;
    }

    @Transactional
    public EndpointResponse registerEndpoint(CreateEndpointRequest request) {
        validateUrl(request.targetUrl());

        String secret = (request.signingSecret() == null || request.signingSecret().isBlank())
                ? generateSigningSecret()
                : request.signingSecret().trim();

        WebhookEndpoint endpoint = new WebhookEndpoint(
                UUID.randomUUID(),
                request.tenantId().trim(),
                request.targetUrl().trim(),
                secret,
                true
        );

        WebhookEndpoint saved = endpointRepository.save(endpoint);
        return EndpointResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<EndpointResponse> listActiveEndpoints(String tenantId) {
        return endpointRepository.findByTenantIdAndActiveTrue(tenantId.trim())
                .stream()
                .map(EndpointResponse::from)
                .toList();
    }

    private void validateUrl(String targetUrl) {
        try {
            URI uri = URI.create(targetUrl.trim());
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                throw new IllegalArgumentException("targetUrl must use http or https scheme");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new IllegalArgumentException("targetUrl must include a valid host");
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid targetUrl: " + targetUrl);
        }
    }

    private String generateSigningSecret() {
        byte[] bytes = new byte[24];
        SECURE_RANDOM.nextBytes(bytes);
        return "whsec_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
