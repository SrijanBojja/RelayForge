package com.relayforge.api.controller;

import com.relayforge.api.dto.CreateEndpointRequest;
import com.relayforge.api.dto.EndpointResponse;
import com.relayforge.api.service.EndpointService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/endpoints")
@Validated
public class EndpointController {

    private final EndpointService endpointService;

    public EndpointController(EndpointService endpointService) {
        this.endpointService = endpointService;
    }

    @PostMapping
    public ResponseEntity<EndpointResponse> registerEndpoint(@Valid @RequestBody CreateEndpointRequest request) {
        EndpointResponse response = endpointService.registerEndpoint(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<EndpointResponse>> listActiveEndpoints(
            @RequestParam @NotBlank(message = "tenantId is required") String tenantId
    ) {
        return ResponseEntity.ok(endpointService.listActiveEndpoints(tenantId));
    }
}
