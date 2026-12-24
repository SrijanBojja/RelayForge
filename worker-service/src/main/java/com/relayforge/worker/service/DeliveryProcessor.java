package com.relayforge.worker.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.relayforge.worker.config.RabbitMqConfig;
import com.relayforge.worker.dto.DeliveryMessage;
import com.relayforge.worker.entity.DeliveryAttempt;
import com.relayforge.worker.entity.DeliveryStatus;
import com.relayforge.worker.repository.DeliveryAttemptRepository;
import com.relayforge.worker.service.WebhookHttpClient.HttpDeliveryResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class DeliveryProcessor {

    private static final Logger log = LoggerFactory.getLogger(DeliveryProcessor.class);
    private static final int MAX_ATTEMPTS = 3;
    private static final long BASE_BACKOFF_SECONDS = 2L;
    private static final long MAX_JITTER_MILLIS = 500L;

    private final DeliveryAttemptRepository deliveryAttemptRepository;
    private final WebhookHttpClient webhookHttpClient;
    private final HmacSigner hmacSigner;
    private final ObjectMapper objectMapper;
    private final RabbitTemplate rabbitTemplate;
    private final TaskScheduler retryTaskScheduler;

    public DeliveryProcessor(
            DeliveryAttemptRepository deliveryAttemptRepository,
            WebhookHttpClient webhookHttpClient,
            HmacSigner hmacSigner,
            ObjectMapper objectMapper,
            RabbitTemplate rabbitTemplate,
            TaskScheduler retryTaskScheduler
    ) {
        this.deliveryAttemptRepository = deliveryAttemptRepository;
        this.webhookHttpClient = webhookHttpClient;
        this.hmacSigner = hmacSigner;
        this.objectMapper = objectMapper;
        this.rabbitTemplate = rabbitTemplate;
        this.retryTaskScheduler = retryTaskScheduler;
    }

    public void process(DeliveryMessage message) {
        Optional<DeliveryAttempt> optionalAttempt = deliveryAttemptRepository.findWithDetailsById(message.attemptId());
        if (optionalAttempt.isEmpty()) {
            log.warn("delivery_attempt_not_found attemptId={} eventId={} endpointId={}",
                    message.attemptId(), message.eventId(), message.endpointId());
            return;
        }

        DeliveryAttempt attempt = optionalAttempt.get();
        if (attempt.getStatus() == DeliveryStatus.DELIVERED || attempt.getStatus() == DeliveryStatus.DLQ) {
            log.info("delivery_already_terminal attemptId={} status={}", attempt.getId(), attempt.getStatus());
            return;
        }

        if (attempt.getAttemptCount() >= MAX_ATTEMPTS) {
            moveToDlq(attempt, message, attempt.getLastHttpStatus(), "Max attempts already reached");
            return;
        }

        String jsonPayload = serializePayload(message);
        String signature = hmacSigner.sign(attempt.getEndpoint().getSigningSecret(), jsonPayload);

        HttpDeliveryResult result = webhookHttpClient.post(
                attempt.getEndpoint().getTargetUrl(),
                jsonPayload,
                signature,
                message.eventId()
        );

        int newAttemptCount = attempt.getAttemptCount() + 1;
        attempt.setAttemptCount(newAttemptCount);
        attempt.setLastHttpStatus(result.statusCode());
        attempt.setUpdatedAt(OffsetDateTime.now());

        if (result.isSuccess()) {
            attempt.setStatus(DeliveryStatus.DELIVERED);
            attempt.setLastError(null);
            attempt.setNextRetryAt(null);
            deliveryAttemptRepository.save(attempt);

            log.info("delivery_succeeded attemptId={} eventId={} endpointId={} attemptCount={} httpStatus={}",
                    attempt.getId(), message.eventId(), message.endpointId(), newAttemptCount, result.statusCode());
            return;
        }

        attempt.setLastError(result.error());

        if (newAttemptCount < MAX_ATTEMPTS) {
            Duration delay = calculateBackoffWithJitter(newAttemptCount);
            OffsetDateTime nextRetryAt = OffsetDateTime.now().plus(delay);
            attempt.setStatus(DeliveryStatus.RETRYING);
            attempt.setNextRetryAt(nextRetryAt);
            deliveryAttemptRepository.save(attempt);

            log.warn("delivery_retrying attemptId={} eventId={} endpointId={} attemptCount={} httpStatus={} error=\"{}\" retryDelayMs={} nextRetryAt={}",
                    attempt.getId(), message.eventId(), message.endpointId(), newAttemptCount,
                    result.statusCode(), result.error(), delay.toMillis(), nextRetryAt);

            retryTaskScheduler.schedule(
                    () -> rabbitTemplate.convertAndSend(
                            RabbitMqConfig.EVENTS_EXCHANGE,
                            RabbitMqConfig.DELIVERY_ROUTING_KEY,
                            message
                    ),
                    Instant.now().plus(delay)
            );
        } else {
            moveToDlq(attempt, message, result.statusCode(), result.error());
        }
    }

    private void moveToDlq(DeliveryAttempt attempt, DeliveryMessage message, Integer httpStatus, String error) {
        attempt.setStatus(DeliveryStatus.DLQ);
        attempt.setLastHttpStatus(httpStatus);
        attempt.setLastError(error);
        attempt.setNextRetryAt(null);
        attempt.setUpdatedAt(OffsetDateTime.now());
        deliveryAttemptRepository.save(attempt);

        rabbitTemplate.convertAndSend(
                RabbitMqConfig.DLX_EXCHANGE,
                RabbitMqConfig.DELIVERY_FAILED_ROUTING_KEY,
                message
        );

        log.error("delivery_moved_to_dlq attemptId={} eventId={} endpointId={} attemptCount={} httpStatus={} error=\"{}\"",
                attempt.getId(), message.eventId(), message.endpointId(), attempt.getAttemptCount(), httpStatus, error);
    }

    private Duration calculateBackoffWithJitter(int attemptCount) {
        long exponentialSeconds = BASE_BACKOFF_SECONDS * (1L << (attemptCount - 1));
        long jitterMillis = ThreadLocalRandom.current().nextLong(0, MAX_JITTER_MILLIS + 1);
        return Duration.ofSeconds(exponentialSeconds).plusMillis(jitterMillis);
    }

    private String serializePayload(DeliveryMessage message) {
        try {
            return objectMapper.writeValueAsString(message.payload());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize webhook payload for event " + message.eventId(), ex);
        }
    }
}
