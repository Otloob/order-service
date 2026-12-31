package com.outloob.order_service.listener.delivery;

import com.outloob.order_service.entity.OrderStatus;

/** The order is not ready for this event yet, so it is worth trying again. */
public class EarlyDeliveryEventException extends RuntimeException {

    public EarlyDeliveryEventException(String eventType, OrderStatus status) {
        super(eventType + " arrived while the order is still " + status);
    }
}
