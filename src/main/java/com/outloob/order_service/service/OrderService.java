package com.outloob.order_service.service;

import com.outloob.order_service.client.cart.CartClient;
import com.outloob.order_service.client.cart.CartQuote;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.mapper.OrderMapper;
import com.outloob.order_service.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** What a customer can do with their orders. */
@Service
@RequiredArgsConstructor
public class OrderService {

    private final CartClient cartClient;
    private final OrderMapper orderMapper;
    private final OrderRepository orderRepository;

    /**
     * Turns the customer's cart into an order that waits for payment. The cart is kept until the payment succeeds.
     * No transaction here: the HTTP call must not hold a DB connection, and save() has its own transaction.
     */
    public Order checkout(Long customerId, String deliveryAddress) {
        CartQuote quote = cartClient.getCheckoutQuote(customerId.toString());
        Order order = orderMapper.fromQuote(customerId, deliveryAddress, quote);
        return orderRepository.save(order);
    }
}
