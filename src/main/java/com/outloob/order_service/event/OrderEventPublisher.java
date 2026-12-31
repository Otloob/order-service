package com.outloob.order_service.event;

/**
 * Tells other services that an order changed. Call it inside the transaction that
 * changes the order, so both are saved or neither is. Outside a transaction it fails.
 */
public interface OrderEventPublisher {

    void publish(OrderEvent event);
}
