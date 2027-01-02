package com.outloob.order_service.service;

import com.outloob.order_service.client.cart.CartClient;
import com.outloob.order_service.client.cart.CartQuote;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderItem;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.exception.CartNotReadyForCheckoutException;
import com.outloob.order_service.mapper.OrderMapper;
import com.outloob.order_service.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderServiceTest {

    private static final Long CUSTOMER_ID = 42L;
    private static final UUID KEY = UUID.randomUUID();
    private static final String ADDRESS = "12 Tahrir St, Cairo";

    private final UUID restaurantId = UUID.randomUUID();
    private final UUID burgerId = UUID.randomUUID();

    private final CartClient cartClient = mock(CartClient.class);
    private final OrderRepository orderRepository = mock(OrderRepository.class);
    private final OrderService service = new OrderService(cartClient, new OrderMapper(), orderRepository);

    @BeforeEach
    void saveReturnsTheOrder() {
        when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void copiesEveryAmountFromTheQuote() {
        when(cartClient.getCheckoutQuote("42")).thenReturn(quote());

        Order order = service.checkout(CUSTOMER_ID, KEY, ADDRESS);

        verify(orderRepository).saveAndFlush(order);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(order.getCustomerId()).isEqualTo(CUSTOMER_ID);
        assertThat(order.getRestaurantId()).isEqualTo(restaurantId);
        assertThat(order.getDeliveryAddress()).isEqualTo(ADDRESS);
        assertThat(order.getCartVersion()).isEqualTo(7L);
        assertThat(order.getIdempotencyKey()).isEqualTo(KEY);
        // All different, so two swapped amounts make the test fail.
        assertThat(order.getFoodSubtotal()).isEqualTo(37000L);
        assertThat(order.getPromoDiscount()).isEqualTo(3000L);
        assertThat(order.getDeliveryFee()).isEqualTo(1500L);
        assertThat(order.getServiceFee()).isEqualTo(370L);
        assertThat(order.getSmallOrderFee()).isEqualTo(500L);
        assertThat(order.getTax()).isEqualTo(5442L);
        assertThat(order.getTip()).isEqualTo(1000L);
        assertThat(order.getTotal()).isEqualTo(42812L);
    }

    @Test
    void copiesTheItems() {
        when(cartClient.getCheckoutQuote("42")).thenReturn(quote());

        OrderItem item = service.checkout(CUSTOMER_ID, KEY, ADDRESS).getItems().getFirst();

        assertThat(item.getItemId()).isEqualTo(burgerId);
        assertThat(item.getNameSnapshot()).isEqualTo("Burger");
        assertThat(item.getUnitPrice()).isEqualTo(18500L);
        assertThat(item.getQuantity()).isEqualTo(2);
        assertThat(item.getLineTotal()).isEqualTo(37000L);
        assertThat(item.getOptions()).isEqualTo("opt_cheese,opt_large");
        assertThat(item.getNotes()).isEqualTo("no onions");
    }

    @Test
    void savesNothingWhenTheCartIsNotReady() {
        when(cartClient.getCheckoutQuote("42")).thenThrow(new CartNotReadyForCheckoutException("CART_EMPTY", null));

        assertThatThrownBy(() -> service.checkout(CUSTOMER_ID, KEY, ADDRESS))
                .isInstanceOf(CartNotReadyForCheckoutException.class);

        verify(orderRepository, never()).saveAndFlush(any());
    }

    private CartQuote quote() {
        CartQuote.Line burger = new CartQuote.Line(
                burgerId.toString(), "Burger", 18500L, 2, 37000L, List.of("opt_cheese", "opt_large"), "no onions");
        CartQuote.Pricing pricing = new CartQuote.Pricing(37000L, 3000L, 1500L, 370L, 500L, 5442L, 1000L, 42812L);
        return new CartQuote(restaurantId.toString(), "EGP", 7L, List.of(burger), pricing);
    }
}
