package com.outloob.order_service.service;

import com.outloob.order_service.client.RestaurantClient;
import com.outloob.order_service.dto.merchant.RejectReason;
import com.outloob.order_service.entity.ActorType;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.entity.OrderStatusHistory;
import com.outloob.order_service.entity.PaymentMethod;
import com.outloob.order_service.event.OrderEvent;
import com.outloob.order_service.event.OrderEventPublisher;
import com.outloob.order_service.event.OrderEventType;
import com.outloob.order_service.exception.IllegalOrderTransitionException;
import com.outloob.order_service.exception.OrderNotFoundException;
import com.outloob.order_service.exception.RestaurantServiceUnavailableException;
import com.outloob.order_service.mapper.OrderMapper;
import com.outloob.order_service.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MerchantOrderServiceTest {

    private final UUID ownerId = UUID.randomUUID();
    private final OrderMapper orderMapper = new OrderMapper();
    private final OrderRepository orderRepository = mock(OrderRepository.class);
    private final RestaurantClient restaurantClient = mock(RestaurantClient.class);
    private final OrderEventPublisher eventPublisher = mock(OrderEventPublisher.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final MerchantOrderService service = new MerchantOrderService(
            orderRepository, orderMapper, restaurantClient, eventPublisher,
            new TransactionTemplate(transactionManager));

    private Order order;

    @BeforeEach
    void placedOrder() {
        order = orderMapper.createOrder(UUID.randomUUID(), UUID.randomUUID(), PaymentMethod.CARD);
        orderMapper.transitionTo(order, OrderStatus.PLACED);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        when(restaurantClient.isOwner(order.getRestaurantId(), ownerId)).thenReturn(true);
    }

    @Test
    void publishesTheMatchingEventForEachStep() {
        service.accept(order.getId(), ownerId);
        service.startPreparing(order.getId(), ownerId);
        service.markReady(order.getId(), ownerId);

        ArgumentCaptor<OrderEvent> events = ArgumentCaptor.forClass(OrderEvent.class);
        verify(eventPublisher, times(3)).publish(events.capture());
        assertThat(events.getAllValues()).extracting(OrderEvent::type).containsExactly(
                OrderEventType.ORDER_ACCEPTED, OrderEventType.ORDER_PREPARING, OrderEventType.ORDER_READY);
        assertThat(events.getAllValues()).extracting(OrderEvent::status).containsExactly(
                OrderStatus.RESTAURANT_ACCEPTED, OrderStatus.PREPARING, OrderStatus.READY_FOR_PICKUP);
    }

    @Test
    void checksTheOwnerBeforeTheTransactionAndPublishesAfterTheCommit() {
        service.accept(order.getId(), ownerId);

        InOrder steps = inOrder(restaurantClient, transactionManager, eventPublisher);
        steps.verify(restaurantClient).isOwner(order.getRestaurantId(), ownerId);
        steps.verify(transactionManager).getTransaction(any());
        steps.verify(transactionManager).commit(any());
        steps.verify(eventPublisher).publish(any());
    }

    @Test
    void rejectSavesWhoAndWhy() {
        service.reject(order.getId(), ownerId, RejectReason.TOO_BUSY);

        OrderStatusHistory last = order.getHistory().getLast();
        assertThat(last.getToStatus()).isEqualTo(OrderStatus.REJECTED);
        assertThat(last.getActorType()).isEqualTo(ActorType.RESTAURANT);
        assertThat(last.getActorId()).isEqualTo(ownerId);
        assertThat(last.getReason()).isEqualTo("TOO_BUSY");
    }

    @Test
    void repeatedActionChangesNothing() {
        service.accept(order.getId(), ownerId);
        int historyRows = order.getHistory().size();

        assertThat(service.accept(order.getId(), ownerId).status()).isEqualTo(OrderStatus.RESTAURANT_ACCEPTED);

        assertThat(order.getHistory()).hasSize(historyRows);
        verify(eventPublisher, times(1)).publish(any());
    }

    @Test
    void someoneElseCannotChangeTheOrder() {
        assertThatThrownBy(() -> service.accept(order.getId(), UUID.randomUUID()))
                .isInstanceOf(OrderNotFoundException.class);
        assertNothingHappened();
    }

    @Test
    void nothingChangesWhileRestaurantServiceIsDown() {
        when(restaurantClient.isOwner(any(), any())).thenThrow(new RestaurantServiceUnavailableException());

        assertThatThrownBy(() -> service.accept(order.getId(), ownerId))
                .isInstanceOf(RestaurantServiceUnavailableException.class);
        assertNothingHappened();
    }

    @Test
    void forbiddenMovePublishesNothing() {
        assertThatThrownBy(() -> service.markReady(order.getId(), ownerId))
                .isInstanceOf(IllegalOrderTransitionException.class);
        assertNothingHappened();
    }

    @Test
    void failedCommitPublishesNothing() {
        doThrow(new ObjectOptimisticLockingFailureException(Order.class, order.getId()))
                .when(transactionManager).commit(any());

        assertThatThrownBy(() -> service.accept(order.getId(), ownerId))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
        verify(eventPublisher, never()).publish(any());
    }

    private void assertNothingHappened() {
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PLACED);
        verify(eventPublisher, never()).publish(any());
    }
}
