package com.relayforge.api.service;

import com.relayforge.api.dto.DeliveryAttemptResponse;
import com.relayforge.api.entity.DeliveryAttempt;
import com.relayforge.api.exception.ResourceNotFoundException;
import com.relayforge.api.repository.DeliveryAttemptRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class DeliveryService {

    private final DeliveryAttemptRepository deliveryAttemptRepository;

    public DeliveryService(DeliveryAttemptRepository deliveryAttemptRepository) {
        this.deliveryAttemptRepository = deliveryAttemptRepository;
    }

    @Transactional(readOnly = true)
    public DeliveryAttemptResponse getDeliveryAttempt(UUID id) {
        DeliveryAttempt attempt = deliveryAttemptRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery attempt not found: " + id));
        return DeliveryAttemptResponse.from(attempt);
    }
}
