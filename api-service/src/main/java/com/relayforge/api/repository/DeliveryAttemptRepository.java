package com.relayforge.api.repository;

import com.relayforge.api.entity.DeliveryAttempt;
import com.relayforge.api.entity.DeliveryStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;
import java.util.UUID;

public interface DeliveryAttemptRepository extends JpaRepository<DeliveryAttempt, UUID> {

    @EntityGraph(attributePaths = {"event", "endpoint"})
    Page<DeliveryAttempt> findByStatusOrderByUpdatedAtDesc(DeliveryStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"event", "endpoint"})
    Page<DeliveryAttempt> findAllByOrderByUpdatedAtDesc(Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = {"event", "endpoint"})
    Optional<DeliveryAttempt> findWithLockById(UUID id);
}
