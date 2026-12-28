package com.outloob.order_service.exception;

public class RestaurantServiceUnavailableException extends RuntimeException {

    public RestaurantServiceUnavailableException() {
        super("Restaurant service is unavailable. Try again later");
    }
}
