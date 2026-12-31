package com.outloob.order_service.entity;

import com.outloob.order_service.exception.IllegalOrderTransitionException;
import com.outloob.order_service.mapper.OrderMapper;
import com.outloob.order_service.repository.OrderRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
class OrderTest {

    private final OrderMapper orderMapper = new OrderMapper();

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void savesAndReadsAnOrderWithItsItems() {
        UUID customerId = UUID.randomUUID();
        UUID restaurantId = UUID.randomUUID();

        Order order = orderMapper.createOrder(customerId, restaurantId, PaymentMethod.CASH);
        orderMapper.addItem(order, orderMapper.createItem(UUID.randomUUID(), "Burger", 15000L, 2));
        orderMapper.addItem(order, orderMapper.createItem(UUID.randomUUID(), "Cola", 2500L, 1));

        Order saved = orderRepository.saveAndFlush(order);
        UUID orderId = saved.getId();
        entityManager.clear();

        Order loaded = orderRepository.findById(orderId).orElseThrow();

        assertThat(loaded.getCustomerId()).isEqualTo(customerId);
        assertThat(loaded.getRestaurantId()).isEqualTo(restaurantId);
        assertThat(loaded.getShortCode()).hasSize(8);
        assertThat(loaded.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(loaded.getPaymentMethod()).isEqualTo(PaymentMethod.CASH);
        assertThat(loaded.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING_COLLECTION);
        assertThat(loaded.getCurrency()).isEqualTo("EGP");
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(loaded.getUpdatedAt()).isNotNull();
        assertThat(loaded.getItems()).hasSize(2);

        assertThat(loaded.getFoodSubtotal()).isEqualTo(32500L);
        assertThat(loaded.getTotal()).isEqualTo(32500L);

        OrderItem burger = loaded.getItems().stream()
                .filter(item -> item.getNameSnapshot().equals("Burger"))
                .findFirst()
                .orElseThrow();

        assertThat(burger.getUnitPrice()).isEqualTo(15000L);
        assertThat(burger.getQuantity()).isEqualTo(2);
        assertThat(burger.getLineTotal()).isEqualTo(30000L);
    }

    @Test
    void pendingPaymentCanTransitionToPlacedAndWritesHistory() {
        Order order = orderMapper.createOrder(UUID.randomUUID(), UUID.randomUUID(), PaymentMethod.CARD);

        OrderStatusHistory row = orderMapper.transitionTo(order, OrderStatus.PLACED);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(order.getPaymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(order.getPlacedAt()).isNotNull();
        assertThat(row).isNotNull();
        assertThat(row.getFromStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(row.getToStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(row.getActorType()).isEqualTo(ActorType.SYSTEM);
        assertThat(order.getHistory()).hasSize(2);
    }

    @Test
    void transitionHistoryIsPersistedWithTheOrder() {
        Order order = orderMapper.createOrder(UUID.randomUUID(), UUID.randomUUID(), PaymentMethod.CARD);
        orderMapper.transitionTo(order, OrderStatus.PLACED, ActorType.CUSTOMER, UUID.randomUUID(), null, null);

        Order saved = orderRepository.saveAndFlush(order);
        UUID orderId = saved.getId();
        entityManager.clear();

        Order loaded = orderRepository.findById(orderId).orElseThrow();

        assertThat(loaded.getHistory()).hasSize(2);
        assertThat(loaded.getHistory().get(0).getFromStatus()).isNull();
        assertThat(loaded.getHistory().get(0).getToStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(loaded.getHistory().get(1).getFromStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(loaded.getHistory().get(1).getToStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(loaded.getHistory().get(1).getActorType()).isEqualTo(ActorType.CUSTOMER);
    }

    @Test
    void sameStatusTransitionIsANoOp() {
        Order order = orderMapper.createOrder(UUID.randomUUID(), UUID.randomUUID(), PaymentMethod.WALLET);

        OrderStatusHistory row = orderMapper.transitionTo(order, OrderStatus.PENDING_PAYMENT);

        assertThat(row).isNull();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(order.getHistory()).hasSize(1);
    }

    @Test
    void pendingPaymentCannotTransitionToDelivered() {
        Order order = orderMapper.createOrder(UUID.randomUUID(), UUID.randomUUID(), PaymentMethod.WALLET);

        assertThatThrownBy(() -> orderMapper.transitionTo(order, OrderStatus.DELIVERED))
                .isInstanceOf(IllegalOrderTransitionException.class)
                .hasMessageContaining("PENDING_PAYMENT")
                .hasMessageContaining("DELIVERED");

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(order.getHistory()).hasSize(1);
    }

    @Test
    void lineTotalIsUnitPriceTimesQuantity() {
        OrderItem item = orderMapper.createItem(UUID.randomUUID(), "Burger", 15000L, 2);

        assertThat(item.getLineTotal()).isEqualTo(30000L);
    }

    @Test
    void statusAndPaymentMethodHelpersWork() {
        assertThat(OrderStatus.DELIVERED.isTerminal()).isTrue();
        assertThat(OrderStatus.CANCELLED.isTerminal()).isTrue();
        assertThat(OrderStatus.PENDING_PAYMENT.isTerminal()).isFalse();

        assertThat(OrderStatus.PLACED.isActive()).isTrue();
        assertThat(OrderStatus.OUT_FOR_DELIVERY.isActive()).isTrue();
        assertThat(OrderStatus.PENDING_PAYMENT.isActive()).isFalse();

        assertThat(PaymentMethod.CARD.requiresAuthorization()).isTrue();
        assertThat(PaymentMethod.WALLET.requiresAuthorization()).isTrue();
        assertThat(PaymentMethod.CASH.requiresAuthorization()).isFalse();
    }
}
