package com.otloob.order.domain;

import java.util.Set;

public enum OrderStatus {

    PENDING_PAYMENT,
    PLACED,
    PAYMENT_FAILED,
    ACCEPTED,
    REJECTED,
    PREPARING,
    READY,
    PICKED_UP,
    DELIVERED,
    CANCELLED;

    /** الحالات اللي ينفع الطلب يروحلها من الحالة دي */
    public Set<OrderStatus> allowedNext() {
        return switch (this) {
            case PENDING_PAYMENT -> Set.of(PLACED, PAYMENT_FAILED, CANCELLED);
            case PLACED          -> Set.of(ACCEPTED, REJECTED, CANCELLED);
            case ACCEPTED        -> Set.of(PREPARING);
            case PREPARING       -> Set.of(READY);
            case READY           -> Set.of(PICKED_UP);
            case PICKED_UP       -> Set.of(DELIVERED);
            case DELIVERED, REJECTED, CANCELLED, PAYMENT_FAILED -> Set.of(); // نهاية السكة
        };
    }

    public boolean canMoveTo(OrderStatus next) {
        return allowedNext().contains(next);
    }

    public boolean isFinal() {
        return allowedNext().isEmpty();
    }
}