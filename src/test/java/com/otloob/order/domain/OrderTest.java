package com.otloob.order.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OrderTest {

    private Order newOrder() {
        return Order.create(33L, 7L, 12L,
                44000, 2957, 0, 46957,
                "12 Tahrir St, Cairo", "No onions please");
    }

    @Test
    void newOrderStartsAsPendingPaymentWithOneHistoryRow() {
        Order order = newOrder();

        assertEquals(OrderStatus.PENDING_PAYMENT, order.getStatus());
        assertEquals(1, order.getHistory().size());

        OrderStatusHistory first = order.getHistory().get(0);
        assertNull(first.getFromStatus());
        assertEquals(OrderStatus.PENDING_PAYMENT, first.getToStatus());
    }

    @Test
    void validChangeMovesStatusAndRecordsHistory() {
        Order order = newOrder();

        order.changeStatus(OrderStatus.PLACED, ChangedBy.PAYMENT);

        assertEquals(OrderStatus.PLACED, order.getStatus());
        assertEquals(2, order.getHistory().size());

        OrderStatusHistory last = order.getHistory().get(1);
        assertEquals(OrderStatus.PENDING_PAYMENT, last.getFromStatus());
        assertEquals(OrderStatus.PLACED, last.getToStatus());
        assertEquals(ChangedBy.PAYMENT, last.getChangedBy());
    }

    @Test
    void invalidChangeThrowsAndChangesNothing() {
        Order order = newOrder();

        assertThrows(InvalidStatusTransitionException.class,
                () -> order.changeStatus(OrderStatus.ACCEPTED, ChangedBy.RESTAURANT));

        assertEquals(OrderStatus.PENDING_PAYMENT, order.getStatus());
        assertEquals(1, order.getHistory().size());
    }

    @Test
    void addItemLinksItemToOrder() {
        Order order = newOrder();

        order.addItem(12L, "Classic Burger", 24500, 2, "Double, No onion");

        assertEquals(1, order.getItems().size());
        OrderItem item = order.getItems().get(0);
        assertEquals("Classic Burger", item.getName());
        assertSame(order, item.getOrder());
    }
}