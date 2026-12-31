package com.outloob.order_service.listener.delivery;

import com.fasterxml.jackson.annotation.JsonAlias;

import java.time.Instant;
import java.util.UUID;

/**
 * The fields this service reads from {@code delivery.events}. Others are ignored.
 * {@code type} is text because delivery-service also sends types we do not use.
 */
public record DeliveryEvent(
        @JsonAlias("eventType") String type,
        UUID orderId,
        UUID driverId,
        Instant occurredAt
) {

    public static final String DRIVER_ASSIGNED = "DRIVER_ASSIGNED";
    public static final String PICKED_UP = "PICKED_UP";
    public static final String DELIVERED = "DELIVERED";
}
