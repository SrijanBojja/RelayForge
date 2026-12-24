package com.relayforge.api.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.relayforge.api.config.RabbitMqConfig;
import com.relayforge.api.dto.DeliveryMessage;
import com.relayforge.api.dto.IngestEventRequest;
import com.relayforge.api.dto.IngestEventResponse;
import com.relayforge.api.entity.Event;
import com.relayforge.api.entity.WebhookEndpoint;
import com.relayforge.api.repository.DeliveryAttemptRepository;
import com.relayforge.api.repository.EventRepository;
import com.relayforge.api.repository.WebhookEndpointRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventIngestionServiceTest {

    @Mock
    private EventRepository eventRepository;

    @Mock
    private WebhookEndpointRepository endpointRepository;

    @Mock
    private DeliveryAttemptRepository deliveryAttemptRepository;

    @Mock
    private RabbitTemplate rabbitTemplate;

    private TransactionTemplate transactionTemplate;
    private EventIngestionService service;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                return action.doInTransaction(mock(TransactionStatus.class));
            }
        };
        service = new EventIngestionService(
                eventRepository,
                endpointRepository,
                deliveryAttemptRepository,
                rabbitTemplate,
                transactionTemplate
        );
    }

    @Test
    void returnsExistingEventWithoutPublishingWhenDuplicate() throws Exception {
        UUID existingId = UUID.randomUUID();
        Event existing = new Event(
                existingId,
                "tenant-1",
                "idem-123",
                "order.created",
                objectMapper.readTree("{\"orderId\":1}")
        );
        when(eventRepository.findByTenantIdAndIdempotencyKey("tenant-1", "idem-123"))
                .thenReturn(Optional.of(existing));

        IngestEventRequest request = new IngestEventRequest(
                "tenant-1",
                "idem-123",
                "order.created",
                objectMapper.readTree("{\"orderId\":1}")
        );

        IngestEventResponse response = service.ingestEvent(request);

        assertThat(response.eventId()).isEqualTo(existingId);
        assertThat(response.duplicate()).isTrue();
        assertThat(response.deliveryAttemptIds()).isEmpty();
        verify(rabbitTemplate, never()).convertAndSend(any(String.class), any(String.class), any(Object.class));
    }

    @Test
    void savesEventAttemptsAndPublishesMessagesForActiveEndpoints() throws Exception {
        when(eventRepository.findByTenantIdAndIdempotencyKey("tenant-1", "idem-456"))
                .thenReturn(Optional.empty());
        when(eventRepository.saveAndFlush(any(Event.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        WebhookEndpoint endpoint = new WebhookEndpoint(
                UUID.randomUUID(),
                "tenant-1",
                "https://example.com/webhook",
                "whsec_test",
                true
        );
        when(endpointRepository.findByTenantIdAndActiveTrue("tenant-1"))
                .thenReturn(List.of(endpoint));

        IngestEventRequest request = new IngestEventRequest(
                "tenant-1",
                "idem-456",
                "order.created",
                objectMapper.readTree("{\"orderId\":2}")
        );

        IngestEventResponse response = service.ingestEvent(request);

        assertThat(response.duplicate()).isFalse();
        assertThat(response.deliveryAttemptIds()).hasSize(1);
        verify(deliveryAttemptRepository).saveAll(any());

        ArgumentCaptor<DeliveryMessage> messageCaptor = ArgumentCaptor.forClass(DeliveryMessage.class);
        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMqConfig.EVENTS_EXCHANGE),
                eq(RabbitMqConfig.DELIVERY_ROUTING_KEY),
                messageCaptor.capture()
        );

        DeliveryMessage msg = messageCaptor.getValue();
        assertThat(msg.eventId()).isEqualTo(response.eventId());
        assertThat(msg.endpointId()).isEqualTo(endpoint.getId());
        assertThat(msg.targetUrl()).isEqualTo("https://example.com/webhook");
        assertThat(msg.eventType()).isEqualTo("order.created");
    }

    @Test
    void returnsExistingEventWithoutPublishingOnConcurrentUniqueConstraintViolation() throws Exception {
        UUID existingId = UUID.randomUUID();
        Event existing = new Event(
                existingId,
                "tenant-1",
                "idem-race",
                "order.created",
                objectMapper.readTree("{\"orderId\":3}")
        );

        when(eventRepository.findByTenantIdAndIdempotencyKey("tenant-1", "idem-race"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing));
        when(eventRepository.saveAndFlush(any(Event.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        IngestEventRequest request = new IngestEventRequest(
                "tenant-1",
                "idem-race",
                "order.created",
                objectMapper.readTree("{\"orderId\":3}")
        );

        IngestEventResponse response = service.ingestEvent(request);

        assertThat(response.eventId()).isEqualTo(existingId);
        assertThat(response.duplicate()).isTrue();
        assertThat(response.deliveryAttemptIds()).isEmpty();
        verify(deliveryAttemptRepository, never()).saveAll(any());
        verify(rabbitTemplate, never()).convertAndSend(any(String.class), any(String.class), any(Object.class));
    }

    @Test
    void trimsTenantAndIdempotencyKeyBeforeDuplicateCheck() throws Exception {
        UUID existingId = UUID.randomUUID();
        Event existing = new Event(
                existingId,
                "tenant-1",
                "idem-trim",
                "order.created",
                objectMapper.readTree("{\"orderId\":4}")
        );
        when(eventRepository.findByTenantIdAndIdempotencyKey("tenant-1", "idem-trim"))
                .thenReturn(Optional.of(existing));

        IngestEventRequest request = new IngestEventRequest(
                "  tenant-1  ",
                "  idem-trim ",
                "order.created",
                objectMapper.readTree("{\"orderId\":4}")
        );

        IngestEventResponse response = service.ingestEvent(request);

        assertThat(response.eventId()).isEqualTo(existingId);
        assertThat(response.duplicate()).isTrue();
        verify(rabbitTemplate, never()).convertAndSend(any(String.class), any(String.class), any(Object.class));
    }
}
