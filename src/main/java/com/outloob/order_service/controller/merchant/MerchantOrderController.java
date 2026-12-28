package com.outloob.order_service.controller.merchant;

import com.outloob.order_service.common.ApiResponse;
import com.outloob.order_service.common.ApiResponse.PagedData;
import com.outloob.order_service.dto.merchant.MerchantOrderResponse;
import com.outloob.order_service.dto.merchant.RejectOrderRequest;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.service.MerchantOrderService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

// TODO: read the user from the verified token once the gateway sends it. X-User-Id can be faked.
@RestController
@RequestMapping("/api/v1/merchant")
@RequiredArgsConstructor
public class MerchantOrderController {

    private static final String USER_ID = "X-User-Id";

    private static final Set<OrderStatus> INBOX = EnumSet.of(
            OrderStatus.PLACED,
            OrderStatus.RESTAURANT_ACCEPTED,
            OrderStatus.PREPARING,
            OrderStatus.READY_FOR_PICKUP);

    private static final Set<OrderStatus> UNPAID = EnumSet.of(OrderStatus.PENDING_PAYMENT, OrderStatus.FAILED);

    private final MerchantOrderService merchantOrderService;

    @GetMapping("/restaurants/{restaurantId}/orders")
    public ApiResponse<PagedData<MerchantOrderResponse>> findOrders(
            @PathVariable UUID restaurantId,
            @RequestHeader(USER_ID) UUID userId,
            @RequestParam(required = false) Set<OrderStatus> status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        Set<OrderStatus> statuses = status == null || status.isEmpty() ? INBOX : status;
        if (statuses.stream().anyMatch(UNPAID::contains)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unpaid orders cannot be listed");
        }
        return ApiResponse.success(
                PagedData.from(merchantOrderService.findOrders(restaurantId, userId, statuses, page, size)),
                "Orders retrieved successfully");
    }

    @PostMapping("/orders/{orderId}/accept")
    public ApiResponse<MerchantOrderResponse> accept(
            @PathVariable UUID orderId, @RequestHeader(USER_ID) UUID userId) {
        return ApiResponse.success(merchantOrderService.accept(orderId, userId), "Order accepted");
    }

    @PostMapping("/orders/{orderId}/reject")
    public ApiResponse<MerchantOrderResponse> reject(
            @PathVariable UUID orderId,
            @RequestHeader(USER_ID) UUID userId,
            @Valid @RequestBody RejectOrderRequest request) {
        return ApiResponse.success(merchantOrderService.reject(orderId, userId, request.reason()), "Order rejected");
    }

    @PostMapping("/orders/{orderId}/preparing")
    public ApiResponse<MerchantOrderResponse> startPreparing(
            @PathVariable UUID orderId, @RequestHeader(USER_ID) UUID userId) {
        return ApiResponse.success(merchantOrderService.startPreparing(orderId, userId), "Order is being prepared");
    }

    @PostMapping("/orders/{orderId}/ready")
    public ApiResponse<MerchantOrderResponse> markReady(
            @PathVariable UUID orderId, @RequestHeader(USER_ID) UUID userId) {
        return ApiResponse.success(merchantOrderService.markReady(orderId, userId), "Order is ready for pickup");
    }
}
