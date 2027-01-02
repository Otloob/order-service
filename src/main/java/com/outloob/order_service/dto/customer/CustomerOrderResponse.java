package com.outloob.order_service.dto.customer;

import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;

import java.util.UUID;

/** What a customer sees after ordering. Money is in piasters. */
public record CustomerOrderResponse(
        UUID id,
        String shortCode,
        UUID restaurantId,
        OrderStatus status,
        String deliveryAddress,
        long foodSubtotal,
        long promoDiscount,
        long deliveryFee,
        long serviceFee,
        long smallOrderFee,
        long tax,
        long tip,
        long total,
        String currency
) {

    public static CustomerOrderResponse from(Order order) {
        return new CustomerOrderResponse(
                order.getId(),
                order.getShortCode(),
                order.getRestaurantId(),
                order.getStatus(),
                order.getDeliveryAddress(),
                order.getFoodSubtotal(),
                order.getPromoDiscount(),
                order.getDeliveryFee(),
                order.getServiceFee(),
                order.getSmallOrderFee(),
                order.getTax(),
                order.getTip(),
                order.getTotal(),
                order.getCurrency());
    }
}
