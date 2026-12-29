package com.outloob.order_service.exception;

/** cart-service is down, too slow, or answered something unexpected (5xx). Not the customer's fault: 503. */
public class CartServiceUnavailableException extends RuntimeException {

    public CartServiceUnavailableException() {
        super("Cart service is unavailable. Try again later");
    }
}
