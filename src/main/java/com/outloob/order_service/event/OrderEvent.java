package com.outloob.order_service.event;

import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;

import java.time.Instant;
import java.util.UUID;

public record OrderEvent(
        UUID eventId,
        OrderEventType type,
        UUID orderId,
        UUID userId,
        UUID restaurantId,
        OrderStatus status,
        long total,
        String paymentId,
        Instant occurredAt
) {


    public static OrderEvent of(OrderEventType type, Order order) {
        return new OrderEvent(
                UUID.randomUUID(),
                type,
                order.getId(),
                order.getCustomerId(),
                order.getRestaurantId(),
                order.getStatus(),
                order.getTotal(),
                order.getPaymentId(),
                Instant.now());
    }
}
