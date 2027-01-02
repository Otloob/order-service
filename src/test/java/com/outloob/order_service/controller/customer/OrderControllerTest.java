package com.outloob.order_service.controller.customer;

import com.jayway.jsonpath.JsonPath;
import com.outloob.order_service.client.cart.CartClient;
import com.outloob.order_service.client.cart.CartQuote;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.exception.CartNotReadyForCheckoutException;
import com.outloob.order_service.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Runs the real service and database; only cart-service is replaced. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderControllerTest {

    private static final String ADDRESS_BODY = "{\"deliveryAddress\":\"12 Tahrir St, Cairo\"}";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private OrderRepository orderRepository;

    @MockitoBean
    private CartClient cartClient;

    @BeforeEach
    void noOrders() {
        orderRepository.deleteAll();
    }

    @Test
    void createsAnUnpaidOrder() throws Exception {
        when(cartClient.getCheckoutQuote("42")).thenReturn(quote());

        mvc.perform(order(ADDRESS_BODY).header("X-User-Id", 42))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").exists())
                .andExpect(jsonPath("$.data.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.data.total").value(44312));

        List<Order> saved = orderRepository.findAll();
        assertThat(saved).hasSize(1);
        assertThat(saved.getFirst().getCustomerId()).isEqualTo(42L);
        assertThat(saved.getFirst().getDeliveryAddress()).isEqualTo("12 Tahrir St, Cairo");
    }

    @Test
    void needsAUser() throws Exception {
        mvc.perform(order(ADDRESS_BODY)).andExpect(status().isUnauthorized());
    }

    @Test
    void needsAnAddress() throws Exception {
        mvc.perform(order("{\"deliveryAddress\":\" \"}").header("X-User-Id", 42))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("deliveryAddress"));
    }

    @Test
    void tellsTheCustomerWhyTheCartWasRefused() throws Exception {
        when(cartClient.getCheckoutQuote("42"))
                .thenThrow(new CartNotReadyForCheckoutException("CART_NOT_READY_FOR_CHECKOUT", "PRICE_CHANGED"));

        mvc.perform(order(ADDRESS_BODY).header("X-User-Id", 42))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.reason").value("PRICE_CHANGED"));

        assertThat(orderRepository.count()).isZero();
    }

    @Test
    void needsAnIdempotencyKey() throws Exception {
        mvc.perform(post("/api/v1/orders").header("X-User-Id", 42)
                        .contentType(MediaType.APPLICATION_JSON).content(ADDRESS_BODY))
                .andExpect(status().isBadRequest());
    }

    @Test
    void sameKeyGivesTheSameOrderAndAnotherKeyANewOne() throws Exception {
        when(cartClient.getCheckoutQuote("42")).thenReturn(quote());
        UUID key = UUID.randomUUID();

        String first = createWith(key);
        String repeated = createWith(key);
        String another = createWith(UUID.randomUUID());

        assertThat(repeated).isEqualTo(first);
        assertThat(another).isNotEqualTo(first);
        assertThat(orderRepository.count()).isEqualTo(2);
    }

    @Test
    void twoTapsAtTheSameMomentCreateOneOrder() throws Exception {
        // Both requests wait for each other here, so both have already found no existing order.
        CyclicBarrier bothAreHere = new CyclicBarrier(2);
        when(cartClient.getCheckoutQuote("42")).thenAnswer(call -> {
            bothAreHere.await(10, TimeUnit.SECONDS);
            return quote();
        });
        UUID key = UUID.randomUUID();

        try (ExecutorService taps = Executors.newFixedThreadPool(2)) {
            Future<String> first = taps.submit(() -> createWith(key));
            Future<String> second = taps.submit(() -> createWith(key));
            assertThat(first.get()).isEqualTo(second.get());
        }
        assertThat(orderRepository.count()).isEqualTo(1);
    }

    /** Returns the id of the order in the answer. */
    private String createWith(UUID key) throws Exception {
        String answer = mvc.perform(order(ADDRESS_BODY, key).header("X-User-Id", 42))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(answer, "$.data.id");
    }

    private static MockHttpServletRequestBuilder order(String body) {
        return order(body, UUID.randomUUID());
    }

    private static MockHttpServletRequestBuilder order(String body, UUID key) {
        return post("/api/v1/orders").header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static CartQuote quote() {
        CartQuote.Line burger = new CartQuote.Line(
                UUID.randomUUID().toString(), "Burger", 18500L, 2, 37000L, List.of(), null);
        CartQuote.Pricing pricing = new CartQuote.Pricing(37000L, 0L, 1500L, 370L, 0L, 5442L, 0L, 44312L);
        return new CartQuote(UUID.randomUUID().toString(), "EGP", 7L, List.of(burger), pricing);
    }
}
