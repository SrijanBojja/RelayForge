package com.relayforge.worker.entity;

public enum DeliveryStatus {
    PENDING,
    DELIVERED,
    RETRYING,
    FAILED,
    DLQ
}
