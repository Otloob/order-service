package com.outloob.order_service.entity;

/** Who caused an order status change. */
public enum ActorType {
    CUSTOMER,
    RESTAURANT,
    PAYMENT,
    DELIVERY,
    SYSTEM
}
