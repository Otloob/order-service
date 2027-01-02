package com.outloob.order_service.controller.customer;

import com.outloob.order_service.common.ApiResponse;
import com.outloob.order_service.dto.customer.CreateOrderRequest;
import com.outloob.order_service.dto.customer.CustomerOrderResponse;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// TODO: read the user from the verified token once the gateway sends it. X-User-Id can be faked.
@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    /**
     * Orders everything in the customer's cart. The order then waits for payment.
     * The app creates one Idempotency-Key per order and sends it again when it retries.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CustomerOrderResponse> create(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request) {
        Order order = orderService.checkout(userId, idempotencyKey, request.deliveryAddress());
        return ApiResponse.success(CustomerOrderResponse.from(order), "Order created");
    }
}
