package com.relayforge.api.controller;

import com.relayforge.api.dto.DeliveryAttemptResponse;
import com.relayforge.api.service.DeliveryService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/deliveries")
public class DeliveryController {

    private final DeliveryService deliveryService;

    public DeliveryController(DeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    @GetMapping("/{id}")
    public ResponseEntity<DeliveryAttemptResponse> getDeliveryAttempt(@PathVariable UUID id) {
        return ResponseEntity.ok(deliveryService.getDeliveryAttempt(id));
    }
}
