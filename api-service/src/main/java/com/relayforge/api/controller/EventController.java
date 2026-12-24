package com.relayforge.api.controller;

import com.relayforge.api.dto.IngestEventRequest;
import com.relayforge.api.dto.IngestEventResponse;
import com.relayforge.api.service.EventIngestionService;
import com.relayforge.api.service.RedisRateLimiter;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/events")
public class EventController {

    private final EventIngestionService eventIngestionService;
    private final RedisRateLimiter redisRateLimiter;

    public EventController(EventIngestionService eventIngestionService, RedisRateLimiter redisRateLimiter) {
        this.eventIngestionService = eventIngestionService;
        this.redisRateLimiter = redisRateLimiter;
    }

    @PostMapping
    public ResponseEntity<IngestEventResponse> ingestEvent(@Valid @RequestBody IngestEventRequest request) {
        redisRateLimiter.checkLimit(request.tenantId());
        IngestEventResponse response = eventIngestionService.ingestEvent(request);
        HttpStatus status = response.duplicate() ? HttpStatus.OK : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(response);
    }
}
