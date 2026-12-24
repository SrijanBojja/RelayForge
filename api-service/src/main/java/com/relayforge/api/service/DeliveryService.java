package com.relayforge.api.service;

import com.relayforge.api.config.RabbitMqConfig;
import com.relayforge.api.dto.DeliveryAttemptResponse;
import com.relayforge.api.dto.DeliveryMessage;
import com.relayforge.api.entity.DeliveryAttempt;
import com.relayforge.api.entity.DeliveryStatus;
import com.relayforge.api.exception.DeliveryReplayConflictException;
import com.relayforge.api.exception.ResourceNotFoundException;
import com.relayforge.api.repository.DeliveryAttemptRepository;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
public class DeliveryService {

    private static final int MAX_PAGE_SIZE = 100;

    private final DeliveryAttemptRepository deliveryAttemptRepository;
    private final RabbitTemplate rabbitTemplate;
    private final TransactionTemplate transactionTemplate;

    public DeliveryService(
            DeliveryAttemptRepository deliveryAttemptRepository,
            RabbitTemplate rabbitTemplate,
            TransactionTemplate transactionTemplate
    ) {
        this.deliveryAttemptRepository = deliveryAttemptRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.transactionTemplate = transactionTemplate;
    }

    @Transactional(readOnly = true)
    public DeliveryAttemptResponse getDeliveryAttempt(UUID id) {
        DeliveryAttempt attempt = deliveryAttemptRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery attempt not found: " + id));
        return DeliveryAttemptResponse.from(attempt);
    }

    @Transactional(readOnly = true)
    public Page<DeliveryAttemptResponse> listDeliveryAttempts(DeliveryStatus status, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(safePage, safeSize);

        Page<DeliveryAttempt> attempts = (status != null)
                ? deliveryAttemptRepository.findByStatusOrderByUpdatedAtDesc(status, pageable)
                : deliveryAttemptRepository.findAllByOrderByUpdatedAtDesc(pageable);

        return attempts.map(DeliveryAttemptResponse::from);
    }

    public DeliveryAttemptResponse replayDeliveryAttempt(UUID id) {
        ReplayResult result = transactionTemplate.execute(txStatus -> prepareReplay(id));
        if (result == null) {
            throw new IllegalStateException("Failed to prepare replay for delivery attempt: " + id);
        }

        rabbitTemplate.convertAndSend(
                RabbitMqConfig.EVENTS_EXCHANGE,
                RabbitMqConfig.DELIVERY_ROUTING_KEY,
                result.message()
        );

        return result.response();
    }

    private ReplayResult prepareReplay(UUID id) {
        DeliveryAttempt attempt = deliveryAttemptRepository.findWithLockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery attempt not found: " + id));

        if (attempt.getStatus() != DeliveryStatus.DLQ) {
            throw new DeliveryReplayConflictException(
                    "Delivery attempt " + id + " cannot be replayed because status is " + attempt.getStatus() + " (expected DLQ)"
            );
        }

        attempt.setStatus(DeliveryStatus.PENDING);
        attempt.setAttemptCount(0);
        attempt.setLastError(null);
        attempt.setLastHttpStatus(null);
        attempt.setNextRetryAt(null);
        attempt.setUpdatedAt(OffsetDateTime.now());

        DeliveryAttempt saved = deliveryAttemptRepository.save(attempt);

        DeliveryMessage message = new DeliveryMessage(
                saved.getId(),
                saved.getEvent().getId(),
                saved.getEndpoint().getId(),
                saved.getEndpoint().getTargetUrl(),
                saved.getEvent().getEventType(),
                saved.getEvent().getPayload()
        );

        return new ReplayResult(DeliveryAttemptResponse.from(saved), message);
    }

    private record ReplayResult(DeliveryAttemptResponse response, DeliveryMessage message) {
    }
}
