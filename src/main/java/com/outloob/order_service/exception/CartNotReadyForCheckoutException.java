package com.outloob.order_service.exception;

import lombok.Getter;

/**
 * cart-service answered 422: the customer must fix the cart first (empty, no address, price changed...).
 * The customer can fix it, so order-service answers 422 too, with the same code and reason.
 */
@Getter
public class CartNotReadyForCheckoutException extends RuntimeException {

    /** e.g. CART_EMPTY or CART_NOT_READY_FOR_CHECKOUT */
    private final String code;
    /** e.g. DELIVERY_LOCATION_MISSING or PRICE_CHANGED; may be null */
    private final String reason;

    public CartNotReadyForCheckoutException(String code, String reason) {
        super("Cart cannot be checked out: " + code + (reason == null ? "" : " (" + reason + ")"));
        this.code = code;
        this.reason = reason;
    }
}
