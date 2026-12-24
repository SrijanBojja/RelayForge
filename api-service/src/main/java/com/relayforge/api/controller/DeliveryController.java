package com.relayforge.api.controller;

import com.relayforge.api.dto.DeliveryAttemptResponse;
import com.relayforge.api.entity.DeliveryStatus;
import com.relayforge.api.service.DeliveryService;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/deliveries")
public class DeliveryController {

    private final DeliveryService deliveryService;

    public DeliveryController(DeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    @GetMapping
    public ResponseEntity<Page<DeliveryAttemptResponse>> listDeliveryAttempts(
            @RequestParam(required = false) DeliveryStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(deliveryService.listDeliveryAttempts(status, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<DeliveryAttemptResponse> getDeliveryAttempt(@PathVariable UUID id) {
        return ResponseEntity.ok(deliveryService.getDeliveryAttempt(id));
    }

    @PostMapping("/{id}/replay")
    public ResponseEntity<DeliveryAttemptResponse> replayDeliveryAttempt(@PathVariable UUID id) {
        return ResponseEntity.accepted().body(deliveryService.replayDeliveryAttempt(id));
    }
}
