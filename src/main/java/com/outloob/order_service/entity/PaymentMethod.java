package com.outloob.order_service.entity;

public enum PaymentMethod {
    CARD,
    WALLET,
    CASH;

    public boolean requiresAuthorization() {
        return this != CASH;
    }
}
