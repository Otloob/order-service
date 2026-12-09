package com.outloob.order_service.entity;

public enum PaymentStatus {
    PENDING,
    PENDING_COLLECTION,
    REQUIRES_ACTION,
    AUTHORIZED,
    CAPTURED,
    VOIDED,
    FAILED,
    REFUNDED,
    PARTIALLY_REFUNDED,
    COLLECTED
}
