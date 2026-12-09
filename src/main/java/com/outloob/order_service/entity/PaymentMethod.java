package com.outloob.order_service.entity;

public enum PaymentMethod {
    CARD,
    WALLET,
    UPI,
    CASH;

    public boolean requiresAuthorization() {
        return this != CASH;
    }
}
