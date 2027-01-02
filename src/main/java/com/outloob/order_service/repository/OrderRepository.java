package com.outloob.order_service.repository;

import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    Optional<Order> findByCustomerIdAndIdempotencyKey(Long customerId, UUID idempotencyKey);

    /** {@code placedAt} is empty until payment succeeds, so unpaid orders are never returned. */
    Page<Order> findByRestaurantIdAndStatusInAndPlacedAtIsNotNull(
            UUID restaurantId, Collection<OrderStatus> statuses, Pageable pageable);
}
