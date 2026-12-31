package com.outloob.order_service.mapper;

import com.outloob.order_service.entity.ActorType;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.entity.OrderStatusHistory;
import com.outloob.order_service.entity.PaymentMethod;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class OrderMapperTest {

    private final OrderMapper mapper = new OrderMapper();

    @Test
    void newOrderStartsWithOneHistoryRowFromTheCustomer() {
        Long customerId = 42L;

        Order order = mapper.createOrder(customerId, UUID.randomUUID(), PaymentMethod.CARD);

        assertThat(order.getHistory()).hasSize(1);
        OrderStatusHistory first = order.getHistory().get(0);
        assertThat(first.getFromStatus()).isNull();
        assertThat(first.getToStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(first.getActorType()).isEqualTo(ActorType.CUSTOMER);
        assertThat(order.getCustomerId()).isEqualTo(customerId);
        assertThat(first.getActorId()).isNull();
    }

    @Test
    void totalIsFoodPlusDeliveryFee() {
        Order order = orderWithFood(30000L);

        mapper.applyDeliveryFee(order, 1500L);
        assertThat(order.getTotal()).isEqualTo(31500L);

        mapper.addItem(order, mapper.createItem(UUID.randomUUID(), "Cola", 2500L, 1));
        assertThat(order.getFoodSubtotal()).isEqualTo(32500L);
        assertThat(order.getTotal()).isEqualTo(34000L);
    }

    @Test
    void rejectsNegativeDeliveryFeeAndKeepsTheTotal() {
        Order order = orderWithFood(30000L);

        assertThatIllegalArgumentException().isThrownBy(() -> mapper.applyDeliveryFee(order, -1L));

        assertThat(order.getTotal()).isEqualTo(30000L);
    }

    @Test
    void orderCanGoAllTheWayToDelivered() {
        Order order = orderWithFood(30000L);

        for (OrderStatus next : new OrderStatus[]{
                OrderStatus.PLACED, OrderStatus.RESTAURANT_ACCEPTED, OrderStatus.PREPARING,
                OrderStatus.READY_FOR_PICKUP, OrderStatus.PICKED_UP, OrderStatus.DELIVERED}) {
            mapper.transitionTo(order, next);
        }

        assertThat(order.getStatus()).isEqualTo(OrderStatus.DELIVERED);
        assertThat(order.getDeliveredAt()).isNotNull();
        assertThat(order.getHistory()).hasSize(7);
    }

    private Order orderWithFood(long price) {
        Order order = mapper.createOrder(42L, UUID.randomUUID(), PaymentMethod.CARD);
        mapper.addItem(order, mapper.createItem(UUID.randomUUID(), "Burger", price, 1));
        return order;
    }
}
