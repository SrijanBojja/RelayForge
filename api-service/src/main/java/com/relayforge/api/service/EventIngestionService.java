package com.relayforge.api.service;

import com.relayforge.api.config.RabbitMqConfig;
import com.relayforge.api.dto.DeliveryMessage;
import com.relayforge.api.dto.IngestEventRequest;
import com.relayforge.api.dto.IngestEventResponse;
import com.relayforge.api.entity.DeliveryAttempt;
import com.relayforge.api.entity.DeliveryStatus;
import com.relayforge.api.entity.Event;
import com.relayforge.api.entity.WebhookEndpoint;
import com.relayforge.api.repository.DeliveryAttemptRepository;
import com.relayforge.api.repository.EventRepository;
import com.relayforge.api.repository.WebhookEndpointRepository;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class EventIngestionService {

    private final EventRepository eventRepository;
    private final WebhookEndpointRepository endpointRepository;
    private final DeliveryAttemptRepository deliveryAttemptRepository;
    private final RabbitTemplate rabbitTemplate;
    private final TransactionTemplate transactionTemplate;

    public EventIngestionService(
            EventRepository eventRepository,
            WebhookEndpointRepository endpointRepository,
            DeliveryAttemptRepository deliveryAttemptRepository,
            RabbitTemplate rabbitTemplate,
            TransactionTemplate transactionTemplate
    ) {
        this.eventRepository = eventRepository;
        this.endpointRepository = endpointRepository;
        this.deliveryAttemptRepository = deliveryAttemptRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.transactionTemplate = transactionTemplate;
    }

    public IngestEventResponse ingestEvent(IngestEventRequest request) {
        String tenantId = request.tenantId().trim();
        String idempotencyKey = request.idempotencyKey().trim();

        Optional<Event> existing = eventRepository.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey);
        if (existing.isPresent()) {
            return new IngestEventResponse(existing.get().getId(), true, List.of());
        }

        PersistenceResult result;
        try {
            result = transactionTemplate.execute(status -> persistEventAndAttempts(tenantId, idempotencyKey, request));
        } catch (DataIntegrityViolationException ex) {
            Event duplicateEvent = eventRepository.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey)
                    .orElseThrow(() -> ex);
            return new IngestEventResponse(duplicateEvent.getId(), true, List.of());
        }

        if (result == null) {
            throw new IllegalStateException("Failed to persist event");
        }

        for (DeliveryMessage message : result.messages()) {
            rabbitTemplate.convertAndSend(
                    RabbitMqConfig.EVENTS_EXCHANGE,
                    RabbitMqConfig.DELIVERY_ROUTING_KEY,
                    message
            );
        }

        List<UUID> attemptIds = result.messages().stream()
                .map(DeliveryMessage::attemptId)
                .toList();

        return new IngestEventResponse(result.eventId(), false, attemptIds);
    }

    private PersistenceResult persistEventAndAttempts(String tenantId, String idempotencyKey, IngestEventRequest request) {
        Event event = new Event(
                UUID.randomUUID(),
                tenantId,
                idempotencyKey,
                request.eventType().trim(),
                request.payload()
        );
        Event savedEvent = eventRepository.saveAndFlush(event);

        List<WebhookEndpoint> activeEndpoints = endpointRepository.findByTenantIdAndActiveTrue(tenantId);
        List<DeliveryAttempt> attempts = new ArrayList<>(activeEndpoints.size());
        List<DeliveryMessage> messages = new ArrayList<>(activeEndpoints.size());

        for (WebhookEndpoint endpoint : activeEndpoints) {
            UUID attemptId = UUID.randomUUID();
            DeliveryAttempt attempt = new DeliveryAttempt(attemptId, savedEvent, endpoint, DeliveryStatus.PENDING);
            attempts.add(attempt);

            messages.add(new DeliveryMessage(
                    attemptId,
                    savedEvent.getId(),
                    endpoint.getId(),
                    endpoint.getTargetUrl(),
                    savedEvent.getEventType(),
                    savedEvent.getPayload()
            ));
        }

        if (!attempts.isEmpty()) {
            deliveryAttemptRepository.saveAll(attempts);
        }

        return new PersistenceResult(savedEvent.getId(), messages);
    }

    private record PersistenceResult(UUID eventId, List<DeliveryMessage> messages) {
    }
}
