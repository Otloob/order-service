package com.outloob.order_service.exception;

/** Also used when the caller does not own the order, so its existence is not revealed. */
public class OrderNotFoundException extends RuntimeException {

    public OrderNotFoundException() {
        super("Order not found");
    }
}
