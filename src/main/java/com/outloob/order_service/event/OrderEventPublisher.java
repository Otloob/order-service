package com.outloob.order_service.event;

/** Tells other services that an order changed. */
public interface OrderEventPublisher {

    void publish(OrderEvent event);
}
