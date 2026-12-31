package com.outloob.order_service.service;

import com.outloob.order_service.entity.ActorType;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.event.OrderEvent;
import com.outloob.order_service.event.OrderEventPublisher;
import com.outloob.order_service.event.OrderEventType;
import com.outloob.order_service.listener.delivery.DeliveryEvent;
import com.outloob.order_service.listener.delivery.EarlyDeliveryEventException;
import com.outloob.order_service.listener.delivery.InvalidDeliveryEventException;
import com.outloob.order_service.mapper.OrderMapper;
import com.outloob.order_service.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Updates orders from delivery events. The same event can arrive twice, so an
 * event the order has already passed is ignored.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeliveryEventService {

    private final OrderRepository orderRepository;
    private final OrderMapper orderMapper;
    private final OrderEventPublisher eventPublisher;

    @Transactional
    public void handle(DeliveryEvent event) {
        switch (event.type()) {
            case DeliveryEvent.DRIVER_ASSIGNED -> assignDriver(event);
            case DeliveryEvent.PICKED_UP -> pickUp(event);
            case DeliveryEvent.DELIVERED -> deliver(event);
            default -> log.debug("Ignored delivery event: type={} orderId={}", event.type(), event.orderId());
        }
    }

    private void assignDriver(DeliveryEvent event) {
        if (event.driverId() == null) {
            throw new InvalidDeliveryEventException("DRIVER_ASSIGNED has no driverId");
        }
        Order order = findOpenOrder(event);
        if (order.getStatus() != OrderStatus.DELIVERED) {
            order.setDriverId(event.driverId());
        }
    }

    private void pickUp(DeliveryEvent event) {
        Order order = findOpenOrder(event);
        if (order.getStatus() != OrderStatus.DELIVERED) {
            moveTo(OrderStatus.PICKED_UP, order, event);
        }
    }

    private void deliver(DeliveryEvent event) {
        Order order = findOpenOrder(event);
        if (moveTo(OrderStatus.DELIVERED, order, event)) {
            eventPublisher.publish(OrderEvent.of(OrderEventType.ORDER_DELIVERED, order));
        }
    }

    /** Returns false if the order already has this status. */
    private boolean moveTo(OrderStatus next, Order order, DeliveryEvent event) {
        OrderStatus current = order.getStatus();
        if (current != next && !current.canTransitionTo(next)) {
            throw new EarlyDeliveryEventException(event.type(), current);
        }
        UUID driverId = event.driverId() != null ? event.driverId() : order.getDriverId();
        return orderMapper.transitionTo(
                order, next, ActorType.DELIVERY, driverId, null, event.occurredAt()) != null;
    }

    /** Rejected, cancelled, failed and unpaid orders have no delivery. */
    private Order findOpenOrder(DeliveryEvent event) {
        if (event.orderId() == null) {
            throw new InvalidDeliveryEventException(event.type() + " has no orderId");
        }
        Order order = orderRepository.findById(event.orderId())
                .orElseThrow(() -> new InvalidDeliveryEventException("Unknown order " + event.orderId()));
        if (!order.getStatus().isActive() && order.getStatus() != OrderStatus.DELIVERED) {
            throw new InvalidDeliveryEventException(
                    event.type() + " arrived for order " + order.getId() + " which is " + order.getStatus());
        }
        return order;
    }
}
