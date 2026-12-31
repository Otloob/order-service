package com.outloob.order_service.service;

import com.outloob.order_service.entity.ActorType;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.entity.OrderStatusHistory;
import com.outloob.order_service.entity.PaymentMethod;
import com.outloob.order_service.event.OrderEvent;
import com.outloob.order_service.event.OrderEventPublisher;
import com.outloob.order_service.event.OrderEventType;
import com.outloob.order_service.listener.delivery.DeliveryEvent;
import com.outloob.order_service.listener.delivery.EarlyDeliveryEventException;
import com.outloob.order_service.listener.delivery.InvalidDeliveryEventException;
import com.outloob.order_service.mapper.OrderMapper;
import com.outloob.order_service.repository.OrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeliveryEventServiceTest {

    private static final Instant AT = Instant.parse("2026-12-28T12:00:00Z");
    private static final List<OrderStatus> PATH = List.of(
            OrderStatus.PENDING_PAYMENT, OrderStatus.PLACED, OrderStatus.RESTAURANT_ACCEPTED, OrderStatus.PREPARING,
            OrderStatus.READY_FOR_PICKUP, OrderStatus.PICKED_UP, OrderStatus.DELIVERED);

    private final UUID driverId = UUID.randomUUID();
    private final OrderMapper orderMapper = new OrderMapper();
    private final OrderRepository orderRepository = mock(OrderRepository.class);
    private final OrderEventPublisher eventPublisher = mock(OrderEventPublisher.class);
    private final DeliveryEventService service =
            new DeliveryEventService(orderRepository, orderMapper, eventPublisher);

    @Test
    void takesAReadyOrderToDelivered() {
        Order order = order(OrderStatus.READY_FOR_PICKUP);

        service.handle(event("DRIVER_ASSIGNED", order));
        assertThat(order.getDriverId()).isEqualTo(driverId);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.READY_FOR_PICKUP);

        service.handle(event("PICKED_UP", order));
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PICKED_UP);
        verify(eventPublisher, never()).publish(any());

        service.handle(event("DELIVERED", order));
        assertThat(order.getStatus()).isEqualTo(OrderStatus.DELIVERED);
        assertThat(order.getDeliveredAt()).isEqualTo(AT);

        OrderStatusHistory last = order.getHistory().getLast();
        assertThat(last.getActorType()).isEqualTo(ActorType.DELIVERY);
        assertThat(last.getActorId()).isEqualTo(driverId);

        ArgumentCaptor<OrderEvent> published = ArgumentCaptor.forClass(OrderEvent.class);
        verify(eventPublisher).publish(published.capture());
        assertThat(published.getValue().type()).isEqualTo(OrderEventType.ORDER_DELIVERED);
        assertThat(published.getValue().status()).isEqualTo(OrderStatus.DELIVERED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"DRIVER_ASSIGNED", "PICKED_UP", "DELIVERED"})
    void ignoresEventsTheOrderHasAlreadyPassed(String type) {
        Order order = order(OrderStatus.DELIVERED);
        int historyRows = order.getHistory().size();

        service.handle(event(type, order));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.DELIVERED);
        assertThat(order.getHistory()).hasSize(historyRows);
        verify(eventPublisher, never()).publish(any());
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"PLACED", "RESTAURANT_ACCEPTED", "PREPARING"})
    void pickUpBeforeTheFoodIsReadyIsTooEarly(OrderStatus status) {
        Order order = order(status);

        assertThatThrownBy(() -> service.handle(event("PICKED_UP", order)))
                .isInstanceOf(EarlyDeliveryEventException.class);
        assertThat(order.getStatus()).isEqualTo(status);
    }

    @Test
    void deliveryBeforePickUpIsTooEarly() {
        Order order = order(OrderStatus.READY_FOR_PICKUP);

        assertThatThrownBy(() -> service.handle(event("DELIVERED", order)))
                .isInstanceOf(EarlyDeliveryEventException.class);
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = {"PENDING_PAYMENT", "REJECTED", "CANCELLED", "FAILED"})
    void ordersWithoutADeliveryAreInvalid(OrderStatus status) {
        Order order = order(status);

        for (String type : List.of("DRIVER_ASSIGNED", "PICKED_UP", "DELIVERED")) {
            assertThatThrownBy(() -> service.handle(event(type, order)))
                    .isInstanceOf(InvalidDeliveryEventException.class);
        }
        assertThat(order.getDriverId()).isNull();
    }

    @Test
    void eventsWithMissingDataAreInvalid() {
        Order order = order(OrderStatus.PREPARING);

        assertThatThrownBy(() -> service.handle(new DeliveryEvent("DRIVER_ASSIGNED", order.getId(), null, AT)))
                .isInstanceOf(InvalidDeliveryEventException.class);
        assertThatThrownBy(() -> service.handle(new DeliveryEvent("PICKED_UP", null, driverId, AT)))
                .isInstanceOf(InvalidDeliveryEventException.class);
        assertThatThrownBy(() -> service.handle(new DeliveryEvent("PICKED_UP", UUID.randomUUID(), driverId, AT)))
                .isInstanceOf(InvalidDeliveryEventException.class);
    }

    @Test
    void ignoresOtherTypes() {
        service.handle(new DeliveryEvent("DRIVER_OFFERED", null, null, null));

        verify(orderRepository, never()).findById(any());
    }

    private DeliveryEvent event(String type, Order order) {
        return new DeliveryEvent(type, order.getId(), driverId, AT);
    }

    private Order order(OrderStatus status) {
        Order order = orderMapper.createOrder(UUID.randomUUID(), UUID.randomUUID(), PaymentMethod.CARD);
        if (PATH.contains(status)) {
            PATH.subList(1, PATH.indexOf(status) + 1).forEach(next -> orderMapper.transitionTo(order, next));
        } else {
            if (status == OrderStatus.REJECTED) {
                orderMapper.transitionTo(order, OrderStatus.PLACED);
            }
            orderMapper.transitionTo(order, status);
        }
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        return order;
    }
}
