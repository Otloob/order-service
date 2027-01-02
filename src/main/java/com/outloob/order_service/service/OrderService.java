package com.outloob.order_service.service;

import com.outloob.order_service.client.cart.CartClient;
import com.outloob.order_service.client.cart.CartQuote;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.mapper.OrderMapper;
import com.outloob.order_service.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

/** What a customer can do with their orders. */
@Service
@RequiredArgsConstructor
public class OrderService {

    private final CartClient cartClient;
    private final OrderMapper orderMapper;
    private final OrderRepository orderRepository;

    /**
     * Turns the customer's cart into an order that waits for payment. The cart is kept until the payment succeeds.
     * A repeated request (same key) gets the first order back.
     * No transaction here: the HTTP call must not hold a DB connection, and saving has its own transaction.
     */
    public Order checkout(Long customerId, UUID idempotencyKey, String deliveryAddress) {
        Optional<Order> existing = orderRepository.findByCustomerIdAndIdempotencyKey(customerId, idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        CartQuote quote = cartClient.getCheckoutQuote(customerId.toString());
        Order order = orderMapper.fromQuote(customerId, deliveryAddress, quote);
        order.setIdempotencyKey(idempotencyKey);
        try {
            return orderRepository.saveAndFlush(order);
        } catch (DataIntegrityViolationException ex) {
            // Two taps at the same moment: both found nothing, the database accepted only the first.
            return orderRepository.findByCustomerIdAndIdempotencyKey(customerId, idempotencyKey)
                    .orElseThrow(() -> ex);
        }
    }
}
