package com.outloob.order_service.entity;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static com.outloob.order_service.entity.OrderStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

class OrderStatusTest {

    /** Statuses missing here must not allow any move. */
    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = Map.of(
            PENDING_PAYMENT, Set.of(PLACED, FAILED, CANCELLED),
            PLACED, Set.of(RESTAURANT_ACCEPTED, REJECTED, CANCELLED),
            RESTAURANT_ACCEPTED, Set.of(PREPARING),
            PREPARING, Set.of(READY_FOR_PICKUP),
            READY_FOR_PICKUP, Set.of(PICKED_UP),
            PICKED_UP, Set.of(DELIVERED));

    @ParameterizedTest
    @EnumSource(OrderStatus.class)
    void allowsExactlyTheAgreedMoves(OrderStatus from) {
        Set<OrderStatus> actual = Arrays.stream(OrderStatus.values())
                .filter(from::canTransitionTo)
                .collect(Collectors.toSet());

        assertThat(actual).isEqualTo(ALLOWED.getOrDefault(from, Set.of()));
        assertThat(from.canTransitionTo(null)).isFalse();
    }
}
