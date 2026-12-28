package com.outloob.order_service.dto.merchant;

import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What a restaurant sees of an order. Money is in piasters. The customer id and
 * address are left out because the restaurant does not need them.
 */
public record MerchantOrderResponse(
        UUID id,
        String shortCode,
        UUID restaurantId,
        OrderStatus status,
        List<MerchantOrderItemResponse> items,
        long foodSubtotal,
        long deliveryFee,
        long total,
        String currency,
        String notes,
        Instant placedAt
) {

    public static MerchantOrderResponse from(Order order) {
        return new MerchantOrderResponse(
                order.getId(),
                order.getShortCode(),
                order.getRestaurantId(),
                order.getStatus(),
                order.getItems().stream().map(MerchantOrderItemResponse::from).toList(),
                order.getFoodSubtotal(),
                order.getDeliveryFee(),
                order.getTotal(),
                order.getCurrency(),
                order.getNotes(),
                order.getPlacedAt());
    }
}
