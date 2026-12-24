package com.relayforge.worker.repository;

import com.relayforge.worker.entity.DeliveryAttempt;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface DeliveryAttemptRepository extends JpaRepository<DeliveryAttempt, UUID> {

    @EntityGraph(attributePaths = {"event", "endpoint"})
    Optional<DeliveryAttempt> findWithDetailsById(UUID id);
}
