package com.relayforge.api.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.relayforge.api.config.RabbitMqConfig;
import com.relayforge.api.dto.DeliveryAttemptResponse;
import com.relayforge.api.dto.DeliveryMessage;
import com.relayforge.api.entity.DeliveryAttempt;
import com.relayforge.api.entity.DeliveryStatus;
import com.relayforge.api.entity.Event;
import com.relayforge.api.entity.WebhookEndpoint;
import com.relayforge.api.exception.DeliveryReplayConflictException;
import com.relayforge.api.exception.ResourceNotFoundException;
import com.relayforge.api.repository.DeliveryAttemptRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeliveryServiceTest {

    @Mock
    private DeliveryAttemptRepository deliveryAttemptRepository;

    @Mock
    private RabbitTemplate rabbitTemplate;

    private DeliveryService deliveryService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        TransactionTemplate transactionTemplate = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                return action.doInTransaction(mock(TransactionStatus.class));
            }
        };
        deliveryService = new DeliveryService(deliveryAttemptRepository, rabbitTemplate, transactionTemplate);
    }

    @Test
    void listsAttemptsFilteredByStatus() throws Exception {
        DeliveryAttempt dlqAttempt = createAttempt(DeliveryStatus.DLQ, 3, "HTTP 502");
        when(deliveryAttemptRepository.findByStatusOrderByUpdatedAtDesc(eq(DeliveryStatus.DLQ), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(dlqAttempt)));

        Page<DeliveryAttemptResponse> page = deliveryService.listDeliveryAttempts(DeliveryStatus.DLQ, 0, 20);

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).status()).isEqualTo(DeliveryStatus.DLQ);
        verify(deliveryAttemptRepository, never()).findAllByOrderByUpdatedAtDesc(any());
    }

    @Test
    void listsAllAttemptsWhenStatusIsNull() throws Exception {
        DeliveryAttempt attempt = createAttempt(DeliveryStatus.DELIVERED, 1, null);
        when(deliveryAttemptRepository.findAllByOrderByUpdatedAtDesc(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(attempt)));

        Page<DeliveryAttemptResponse> page = deliveryService.listDeliveryAttempts(null, 0, 20);

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).status()).isEqualTo(DeliveryStatus.DELIVERED);
    }

    @Test
    void replaysDlqAttemptResetsStateAndPublishesMessage() throws Exception {
        DeliveryAttempt attempt = createAttempt(DeliveryStatus.DLQ, 3, "Non-2xx HTTP status: 502");
        attempt.setLastHttpStatus(502);
        attempt.setNextRetryAt(OffsetDateTime.now().plusSeconds(10));

        when(deliveryAttemptRepository.findWithLockById(attempt.getId())).thenReturn(Optional.of(attempt));
        when(deliveryAttemptRepository.save(any(DeliveryAttempt.class))).thenAnswer(inv -> inv.getArgument(0));

        DeliveryAttemptResponse response = deliveryService.replayDeliveryAttempt(attempt.getId());

        assertThat(response.status()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(response.attemptCount()).isZero();
        assertThat(response.lastError()).isNull();
        assertThat(response.lastHttpStatus()).isNull();
        assertThat(response.nextRetryAt()).isNull();

        ArgumentCaptor<DeliveryMessage> messageCaptor = ArgumentCaptor.forClass(DeliveryMessage.class);
        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMqConfig.EVENTS_EXCHANGE),
                eq(RabbitMqConfig.DELIVERY_ROUTING_KEY),
                messageCaptor.capture()
        );
        DeliveryMessage msg = messageCaptor.getValue();
        assertThat(msg.attemptId()).isEqualTo(attempt.getId());
        assertThat(msg.eventId()).isEqualTo(attempt.getEvent().getId());
        assertThat(msg.endpointId()).isEqualTo(attempt.getEndpoint().getId());
        assertThat(msg.targetUrl()).isEqualTo("https://example.com/webhook");
    }

    @Test
    void throwsConflictWhenReplayingNonDlqAttempt() throws Exception {
        DeliveryAttempt attempt = createAttempt(DeliveryStatus.PENDING, 0, null);
        when(deliveryAttemptRepository.findWithLockById(attempt.getId())).thenReturn(Optional.of(attempt));

        assertThatThrownBy(() -> deliveryService.replayDeliveryAttempt(attempt.getId()))
                .isInstanceOf(DeliveryReplayConflictException.class)
                .hasMessageContaining("PENDING");

        verify(deliveryAttemptRepository, never()).save(any());
        verify(rabbitTemplate, never()).convertAndSend(any(String.class), any(String.class), any(Object.class));
    }

    @Test
    void throwsNotFoundWhenReplayingUnknownAttempt() {
        UUID missingId = UUID.randomUUID();
        when(deliveryAttemptRepository.findWithLockById(missingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> deliveryService.replayDeliveryAttempt(missingId))
                .isInstanceOf(ResourceNotFoundException.class);

        verify(rabbitTemplate, never()).convertAndSend(any(String.class), any(String.class), any(Object.class));
    }

    private DeliveryAttempt createAttempt(DeliveryStatus status, int attemptCount, String lastError) throws Exception {
        WebhookEndpoint endpoint = new WebhookEndpoint(
                UUID.randomUUID(),
                "tenant-1",
                "https://example.com/webhook",
                "whsec_test",
                true
        );
        Event event = new Event(
                UUID.randomUUID(),
                "tenant-1",
                "idem-1",
                "order.created",
                objectMapper.readTree("{\"orderId\":42}")
        );
        DeliveryAttempt attempt = new DeliveryAttempt(UUID.randomUUID(), event, endpoint, status);
        attempt.setAttemptCount(attemptCount);
        attempt.setLastError(lastError);
        attempt.setUpdatedAt(OffsetDateTime.now());
        return attempt;
    }
}
