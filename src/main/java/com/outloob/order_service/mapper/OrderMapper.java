package com.outloob.order_service.mapper;

import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderItem;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.entity.OrderStatusHistory;
import com.outloob.order_service.entity.PaymentMethod;
import com.outloob.order_service.entity.PaymentStatus;
import com.outloob.order_service.exception.IllegalOrderTransitionException;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * All Order behaviour lives here so the JPA entities stay anemic
 * (fields + Lombok getters/setters only).
 */
public class OrderMapper {

    public Order createOrder(UUID customerId, UUID restaurantId, PaymentMethod paymentMethod) {
        Objects.requireNonNull(customerId, "customerId must not be null");
        Objects.requireNonNull(restaurantId, "restaurantId must not be null");
        Objects.requireNonNull(paymentMethod, "paymentMethod must not be null");

        return Order.builder()
                .id(UUID.randomUUID())
                .shortCode(generateShortCode())
                .customerId(customerId)
                .restaurantId(restaurantId)
                .paymentMethod(paymentMethod)
                .paymentStatus(paymentMethod.requiresAuthorization()
                        ? PaymentStatus.PENDING
                        : PaymentStatus.PENDING_COLLECTION)
                .build();
    }

    public OrderItem createItem(UUID itemId,
                                String nameSnapshot,
                                long unitPrice,
                                int quantity,
                                String notes) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be greater than zero");
        }
        if (unitPrice < 0) {
            throw new IllegalArgumentException("unitPrice must not be negative");
        }
        Objects.requireNonNull(itemId, "itemId must not be null");
        Objects.requireNonNull(nameSnapshot, "nameSnapshot must not be null");

        return OrderItem.builder()
                .id(UUID.randomUUID())
                .itemId(itemId)
                .nameSnapshot(nameSnapshot)
                .unitPrice(unitPrice)
                .quantity(quantity)
                .lineTotal(Math.multiplyExact(unitPrice, quantity))
                .notes(notes)
                .build();
    }

    public OrderItem createItem(UUID itemId, String nameSnapshot, long unitPrice, int quantity) {
        return createItem(itemId, nameSnapshot, unitPrice, quantity, null);
    }

    public void addItem(Order order, OrderItem item) {
        Objects.requireNonNull(order, "order must not be null");
        Objects.requireNonNull(item, "item must not be null");

        item.setOrder(order);
        order.getItems().add(item);
        recalculateTotals(order);
    }

    private void recalculateTotals(Order order) {
        long newFoodSubtotal = 0L;
        for (OrderItem item : order.getItems()) {
            newFoodSubtotal = Math.addExact(newFoodSubtotal, item.getLineTotal());
        }
        order.setFoodSubtotal(newFoodSubtotal);
        order.setTotal(newFoodSubtotal);
    }

    public OrderStatusHistory transitionTo(Order order, OrderStatus next) {
        return transitionTo(order, next, "SYSTEM", null, null, Instant.now());
    }

    public OrderStatusHistory transitionTo(Order order,
                                           OrderStatus next,
                                           String actorType,
                                           UUID actorId,
                                           String reason,
                                           Instant at) {
        Objects.requireNonNull(order, "order must not be null");
        Objects.requireNonNull(next, "next status must not be null");

        if (next == order.getStatus()) {
            return null;
        }

        if (!order.getStatus().canTransitionTo(next)) {
            throw new IllegalOrderTransitionException(order.getStatus(), next);
        }

        OrderStatus previous = order.getStatus();
        Instant changedAt = at != null ? at : Instant.now();

        order.setStatus(next);
        if (next == OrderStatus.PLACED) {
            order.setPlacedAt(changedAt);
        }
        if (next == OrderStatus.DELIVERED) {
            order.setDeliveredAt(changedAt);
        }

        OrderStatusHistory historyRow = OrderStatusHistory.builder()
                .order(order)
                .fromStatus(previous)
                .toStatus(next)
                .actorType(actorType)
                .actorId(actorId)
                .reason(reason)
                .at(changedAt)
                .build();
        order.getHistory().add(historyRow);
        return historyRow;
    }

    private static String generateShortCode() {
        return UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 8)
                .toUpperCase(Locale.ROOT);
    }
}
