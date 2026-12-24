package com.relayforge.worker.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.relayforge.worker.config.RabbitMqConfig;
import com.relayforge.worker.dto.DeliveryMessage;
import com.relayforge.worker.entity.DeliveryAttempt;
import com.relayforge.worker.entity.DeliveryStatus;
import com.relayforge.worker.entity.Event;
import com.relayforge.worker.entity.WebhookEndpoint;
import com.relayforge.worker.repository.DeliveryAttemptRepository;
import com.relayforge.worker.service.WebhookHttpClient.HttpDeliveryResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.TaskScheduler;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeliveryProcessorTest {

    @Mock
    private DeliveryAttemptRepository deliveryAttemptRepository;

    @Mock
    private WebhookHttpClient webhookHttpClient;

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private TaskScheduler retryTaskScheduler;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HmacSigner hmacSigner = new HmacSigner();
    private DeliveryProcessor processor;

    @BeforeEach
    void setUp() {
        processor = new DeliveryProcessor(
                deliveryAttemptRepository,
                webhookHttpClient,
                hmacSigner,
                objectMapper,
                rabbitTemplate,
                retryTaskScheduler
        );
    }

    @Test
    void marksDeliveredOn2xxResponse() throws Exception {
        DeliveryAttempt attempt = createAttempt(0, DeliveryStatus.PENDING);
        DeliveryMessage message = createMessage(attempt);

        when(deliveryAttemptRepository.findWithDetailsById(attempt.getId())).thenReturn(Optional.of(attempt));
        when(webhookHttpClient.post(eq("https://example.com/hook"), any(), any(), eq(message.eventId())))
                .thenReturn(new HttpDeliveryResult(200, null));

        processor.process(message);

        assertThat(attempt.getStatus()).isEqualTo(DeliveryStatus.DELIVERED);
        assertThat(attempt.getAttemptCount()).isEqualTo(1);
        assertThat(attempt.getLastHttpStatus()).isEqualTo(200);
        assertThat(attempt.getLastError()).isNull();
        verify(deliveryAttemptRepository).save(attempt);
        verify(retryTaskScheduler, never()).schedule(any(Runnable.class), any(Instant.class));
        verify(rabbitTemplate, never()).convertAndSend(any(String.class), any(String.class), any(Object.class));
    }

    @Test
    void schedulesRetryWhenAttemptCountBelowMax() throws Exception {
        DeliveryAttempt attempt = createAttempt(0, DeliveryStatus.PENDING);
        DeliveryMessage message = createMessage(attempt);

        when(deliveryAttemptRepository.findWithDetailsById(attempt.getId())).thenReturn(Optional.of(attempt));
        when(webhookHttpClient.post(eq("https://example.com/hook"), any(), any(), eq(message.eventId())))
                .thenReturn(new HttpDeliveryResult(500, "Non-2xx HTTP status: 500"));

        processor.process(message);

        assertThat(attempt.getStatus()).isEqualTo(DeliveryStatus.RETRYING);
        assertThat(attempt.getAttemptCount()).isEqualTo(1);
        assertThat(attempt.getLastHttpStatus()).isEqualTo(500);
        assertThat(attempt.getNextRetryAt()).isNotNull();
        verify(deliveryAttemptRepository).save(attempt);
        verify(retryTaskScheduler).schedule(any(Runnable.class), any(Instant.class));
        verify(rabbitTemplate, never()).convertAndSend(eq(RabbitMqConfig.DLX_EXCHANGE), any(String.class), any(Object.class));
    }

    @Test
    void routesToDlqWhenMaxAttemptsReached() throws Exception {
        DeliveryAttempt attempt = createAttempt(2, DeliveryStatus.RETRYING);
        DeliveryMessage message = createMessage(attempt);

        when(deliveryAttemptRepository.findWithDetailsById(attempt.getId())).thenReturn(Optional.of(attempt));
        when(webhookHttpClient.post(eq("https://example.com/hook"), any(), any(), eq(message.eventId())))
                .thenReturn(new HttpDeliveryResult(502, "Non-2xx HTTP status: 502"));

        processor.process(message);

        assertThat(attempt.getStatus()).isEqualTo(DeliveryStatus.DLQ);
        assertThat(attempt.getAttemptCount()).isEqualTo(3);
        assertThat(attempt.getLastHttpStatus()).isEqualTo(502);
        assertThat(attempt.getNextRetryAt()).isNull();
        verify(deliveryAttemptRepository).save(attempt);
        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMqConfig.DLX_EXCHANGE),
                eq(RabbitMqConfig.DELIVERY_FAILED_ROUTING_KEY),
                eq(message)
        );
    }

    @Test
    void hmacSignerProducesExpectedSha256Prefix() {
        String sig = hmacSigner.sign("whsec_secret", "{\"hello\":\"world\"}");
        assertThat(sig).startsWith("sha256=");
        assertThat(sig).hasSize("sha256=".length() + 64);
    }

    private DeliveryAttempt createAttempt(int attemptCount, DeliveryStatus status) throws Exception {
        WebhookEndpoint endpoint = new WebhookEndpoint();
        endpoint.setId(UUID.randomUUID());
        endpoint.setTenantId("tenant-1");
        endpoint.setTargetUrl("https://example.com/hook");
        endpoint.setSigningSecret("whsec_secret");
        endpoint.setActive(true);

        Event event = new Event();
        event.setId(UUID.randomUUID());
        event.setTenantId("tenant-1");
        event.setIdempotencyKey("idem-1");
        event.setEventType("order.created");
        event.setPayload(objectMapper.readTree("{\"orderId\":42}"));

        DeliveryAttempt attempt = new DeliveryAttempt();
        attempt.setId(UUID.randomUUID());
        attempt.setEndpoint(endpoint);
        attempt.setEvent(event);
        attempt.setAttemptCount(attemptCount);
        attempt.setStatus(status);
        return attempt;
    }

    private DeliveryMessage createMessage(DeliveryAttempt attempt) {
        return new DeliveryMessage(
                attempt.getId(),
                attempt.getEvent().getId(),
                attempt.getEndpoint().getId(),
                attempt.getEndpoint().getTargetUrl(),
                attempt.getEvent().getEventType(),
                attempt.getEvent().getPayload()
        );
    }
}
