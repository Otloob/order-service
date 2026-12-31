package com.outloob.order_service.client.cart;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * What cart-service answers to GET /internal/v1/carts/{userId}/checkout-quote.
 * Only the fields order-service needs; unknown fields are ignored (tolerant reader),
 * so cart-service can add fields without breaking us. Money is long piasters.
 *
 * @param version the cart version; send it back to consume so only this cart is deleted
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CartQuote(
        String restaurantId,
        String currency,
        long version,
        List<Line> lines,
        Pricing pricing) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Line(
            String itemId,
            String name,
            long unitPrice,
            int quantity,
            long lineTotal,
            List<String> optionIds,
            String notes) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Pricing(
            long subtotal,
            long promoDiscount,
            long deliveryFee,
            long serviceFee,
            long smallOrderFee,
            long tax,
            long tip,
            long total) {
    }
}
