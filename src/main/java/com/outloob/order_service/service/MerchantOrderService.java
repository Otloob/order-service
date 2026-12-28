package com.outloob.order_service.service;

import com.outloob.order_service.client.RestaurantClient;
import com.outloob.order_service.dto.merchant.MerchantOrderResponse;
import com.outloob.order_service.dto.merchant.RejectReason;
import com.outloob.order_service.entity.ActorType;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.event.OrderEvent;
import com.outloob.order_service.event.OrderEventPublisher;
import com.outloob.order_service.event.OrderEventType;
import com.outloob.order_service.exception.OrderNotFoundException;
import com.outloob.order_service.exception.RestaurantNotFoundException;
import com.outloob.order_service.mapper.OrderMapper;
import com.outloob.order_service.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** What a restaurant can do with its orders. */
@Service
@RequiredArgsConstructor
public class MerchantOrderService {

    private static final Sort OLDEST_FIRST = Sort.by("placedAt", "id");

    private final OrderRepository orderRepository;
    private final OrderMapper orderMapper;
    private final RestaurantClient restaurantClient;
    private final OrderEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;

    public Page<MerchantOrderResponse> findOrders(
            UUID restaurantId, UUID userId, Set<OrderStatus> statuses, int page, int size) {
        if (!restaurantClient.isOwner(restaurantId, userId)) {
            throw new RestaurantNotFoundException();
        }
        return transactionTemplate.execute(tx -> orderRepository
                .findByRestaurantIdAndStatusInAndPlacedAtIsNotNull(
                        restaurantId, statuses, PageRequest.of(page, size, OLDEST_FIRST))
                .map(MerchantOrderResponse::from));
    }

    public MerchantOrderResponse accept(UUID orderId, UUID userId) {
        return changeStatus(orderId, userId, OrderStatus.RESTAURANT_ACCEPTED, OrderEventType.ORDER_ACCEPTED, null);
    }

    public MerchantOrderResponse reject(UUID orderId, UUID userId, RejectReason reason) {
        return changeStatus(orderId, userId, OrderStatus.REJECTED, OrderEventType.ORDER_REJECTED, reason.name());
    }

    public MerchantOrderResponse startPreparing(UUID orderId, UUID userId) {
        return changeStatus(orderId, userId, OrderStatus.PREPARING, OrderEventType.ORDER_PREPARING, null);
    }

    public MerchantOrderResponse markReady(UUID orderId, UUID userId) {
        return changeStatus(orderId, userId, OrderStatus.READY_FOR_PICKUP, OrderEventType.ORDER_READY, null);
    }

    private MerchantOrderResponse changeStatus(
            UUID orderId, UUID userId, OrderStatus next, OrderEventType eventType, String reason) {
        // The HTTP call stays outside the transaction so it does not hold a DB connection.
        UUID restaurantId = findOrder(orderId).getRestaurantId();
        if (!restaurantClient.isOwner(restaurantId, userId)) {
            throw new OrderNotFoundException();
        }

        Change change = transactionTemplate.execute(tx -> {
            Order order = findOrder(orderId);
            boolean changed = orderMapper.transitionTo(
                    order, next, ActorType.RESTAURANT, userId, reason, Instant.now()) != null;
            return new Change(
                    MerchantOrderResponse.from(order),
                    changed ? OrderEvent.of(eventType, order) : null);
        });

        // Only reached after the commit. A repeated action has no event.
        if (change.event() != null) {
            eventPublisher.publish(change.event());
        }
        return change.response();
    }

    private Order findOrder(UUID orderId) {
        return orderRepository.findById(orderId).orElseThrow(OrderNotFoundException::new);
    }

    private record Change(MerchantOrderResponse response, OrderEvent event) {
    }
}
