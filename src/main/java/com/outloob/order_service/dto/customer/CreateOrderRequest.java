package com.outloob.order_service.dto.customer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** What the customer sends. No items or prices: those come from cart-service, never from the client. */
public record CreateOrderRequest(@NotBlank @Size(max = 1000) String deliveryAddress) {
}
