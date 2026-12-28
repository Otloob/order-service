package com.outloob.order_service.entity;

public enum OrderStatus {

    PENDING_PAYMENT,
    PLACED,
    RESTAURANT_ACCEPTED,
    PREPARING,
    READY_FOR_PICKUP,
    DRIVER_ASSIGNED,
    PICKED_UP,
    OUT_FOR_DELIVERY,
    DELIVERED,
    CANCELLED,
    REJECTED,
    FAILED;

    public boolean canTransitionTo(OrderStatus next) {
        if (next == null) {
            return false;
        }

        return switch (this) {
            case PENDING_PAYMENT -> next == PLACED || next == FAILED || next == CANCELLED;
            case PLACED -> next == RESTAURANT_ACCEPTED || next == REJECTED || next == CANCELLED;
            case RESTAURANT_ACCEPTED -> next == PREPARING;
            case PREPARING -> next == READY_FOR_PICKUP;
            case READY_FOR_PICKUP -> next == PICKED_UP;
            case PICKED_UP -> next == DELIVERED;
            // Not used yet: a driver can be assigned before or after the food is
            // ready, so the assignment is stored in Order.driverId instead.
            case DRIVER_ASSIGNED, OUT_FOR_DELIVERY -> false;
            case DELIVERED, CANCELLED, REJECTED, FAILED -> false;
        };
    }

    public boolean isTerminal() {
        return switch (this) {
            case DELIVERED, CANCELLED, REJECTED, FAILED -> true;
            default -> false;
        };
    }

    public boolean isActive() {
        return switch (this) {
            case PLACED, RESTAURANT_ACCEPTED, PREPARING, READY_FOR_PICKUP,
                 DRIVER_ASSIGNED, PICKED_UP, OUT_FOR_DELIVERY -> true;
            default -> false;
        };
    }
}
