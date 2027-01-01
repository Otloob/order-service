package com.outloob.order_service.listener.delivery;

/** The event can never be handled, so trying again does not help. */
public class InvalidDeliveryEventException extends RuntimeException {

    public InvalidDeliveryEventException(String message) {
        super(message);
    }

    public InvalidDeliveryEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
