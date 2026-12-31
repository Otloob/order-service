package com.outloob.order_service.exception;

/** Also used when the caller does not own the restaurant. */
public class RestaurantNotFoundException extends RuntimeException {

    public RestaurantNotFoundException() {
        super("Restaurant not found");
    }
}
