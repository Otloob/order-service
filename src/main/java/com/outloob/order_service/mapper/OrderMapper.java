package com.outloob.order_service.mapper;

import com.outloob.order_service.client.cart.CartQuote;
import com.outloob.order_service.entity.ActorType;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderItem;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.entity.OrderStatusHistory;
import com.outloob.order_service.entity.PaymentMethod;
import com.outloob.order_service.entity.PaymentStatus;
import com.outloob.order_service.exception.IllegalOrderTransitionException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Component
public class OrderMapper {

    public Order createOrder(Long customerId, UUID restaurantId, PaymentMethod paymentMethod) {
        Objects.requireNonNull(customerId, "customerId must not be null");
        Objects.requireNonNull(restaurantId, "restaurantId must not be null");
        Objects.requireNonNull(paymentMethod, "paymentMethod must not be null");

        Order order = Order.builder()
                .id(UUID.randomUUID())
                .shortCode(generateShortCode())
                .customerId(customerId)
                .restaurantId(restaurantId)
                .paymentMethod(paymentMethod)
                .paymentStatus(paymentMethod.requiresAuthorization()
                        ? PaymentStatus.PENDING
                        : PaymentStatus.PENDING_COLLECTION)
                .build();
        // No actorId: that column is still a UUID (merchant code). The customer is order.customerId.
        addHistory(order, null, order.getStatus(), ActorType.CUSTOMER, null, null, Instant.now());
        return order;
    }

    /**
     * Turns the priced cart into an unpaid order. Every amount is copied, never recalculated:
     * the customer must pay exactly what the cart showed.
     */
    public Order fromQuote(Long customerId, String deliveryAddress, CartQuote quote) {
        Order order = createOrder(customerId, UUID.fromString(quote.restaurantId()), PaymentMethod.CARD);
        order.setDeliveryAddress(deliveryAddress);
        order.setCartVersion(quote.version());
        order.setCurrency(quote.currency());

        CartQuote.Pricing pricing = quote.pricing();
        order.setFoodSubtotal(pricing.subtotal());
        order.setPromoDiscount(pricing.promoDiscount());
        order.setDeliveryFee(pricing.deliveryFee());
        order.setServiceFee(pricing.serviceFee());
        order.setSmallOrderFee(pricing.smallOrderFee());
        order.setTax(pricing.tax());
        order.setTip(pricing.tip());
        order.setTotal(pricing.total());

        for (CartQuote.Line line : quote.lines()) {
            OrderItem item = fromQuoteLine(line);
            // Not addItem(): it recalculates the total without the fees and the tax.
            item.setOrder(order);
            order.getItems().add(item);
        }
        return order;
    }

    private OrderItem fromQuoteLine(CartQuote.Line line) {
        OrderItem item = createItem(
                UUID.fromString(line.itemId()), line.name(), line.unitPrice(), line.quantity(), line.notes());
        item.setLineTotal(line.lineTotal());
        item.setOptions(joinOptions(line.optionIds()));
        return item;
    }

    private static String joinOptions(List<String> optionIds) {
        return optionIds == null || optionIds.isEmpty() ? null : String.join(",", optionIds);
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

    public void applyDeliveryFee(Order order, long deliveryFee) {
        Objects.requireNonNull(order, "order must not be null");
        if (deliveryFee < 0) {
            throw new IllegalArgumentException("deliveryFee must not be negative");
        }

        order.setDeliveryFee(deliveryFee);
        recalculateTotals(order);
    }

    private void recalculateTotals(Order order) {
        long newFoodSubtotal = 0L;
        for (OrderItem item : order.getItems()) {
            newFoodSubtotal = Math.addExact(newFoodSubtotal, item.getLineTotal());
        }
        order.setFoodSubtotal(newFoodSubtotal);
        order.setTotal(Math.addExact(newFoodSubtotal, order.getDeliveryFee()));
    }

    public OrderStatusHistory transitionTo(Order order, OrderStatus next) {
        return transitionTo(order, next, ActorType.SYSTEM, null, null, Instant.now());
    }

    public OrderStatusHistory transitionTo(Order order,
                                           OrderStatus next,
                                           ActorType actorType,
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

        return addHistory(order, previous, next, actorType, actorId, reason, changedAt);
    }

    private OrderStatusHistory addHistory(Order order,
                                          OrderStatus from,
                                          OrderStatus to,
                                          ActorType actorType,
                                          UUID actorId,
                                          String reason,
                                          Instant at) {
        OrderStatusHistory historyRow = OrderStatusHistory.builder()
                .order(order)
                .fromStatus(from)
                .toStatus(to)
                .actorType(actorType)
                .actorId(actorId)
                .reason(reason)
                .at(at)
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
