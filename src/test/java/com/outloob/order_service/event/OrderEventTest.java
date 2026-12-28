package com.outloob.order_service.event;

import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.entity.PaymentMethod;
import com.outloob.order_service.mapper.OrderMapper;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OrderEventTest {

    @Test
    void copiesTheOrderFields() {
        OrderMapper mapper = new OrderMapper();
        Order order = mapper.createOrder(UUID.randomUUID(), UUID.randomUUID(), PaymentMethod.CARD);
        mapper.addItem(order, mapper.createItem(UUID.randomUUID(), "Burger", 46957L, 1));
        order.setPaymentId("pay_91x");
        mapper.transitionTo(order, OrderStatus.PLACED);

        OrderEvent event = OrderEvent.of(OrderEventType.ORDER_PLACED, order);

        assertThat(event.eventId()).isNotNull();
        assertThat(event.type()).isEqualTo(OrderEventType.ORDER_PLACED);
        assertThat(event.orderId()).isEqualTo(order.getId());
        assertThat(event.userId()).isEqualTo(order.getCustomerId());
        assertThat(event.restaurantId()).isEqualTo(order.getRestaurantId());
        assertThat(event.status()).isEqualTo(OrderStatus.PLACED);
        assertThat(event.total()).isEqualTo(46957L);
        assertThat(event.paymentId()).isEqualTo("pay_91x");
        assertThat(event.occurredAt()).isNotNull();
    }
}
