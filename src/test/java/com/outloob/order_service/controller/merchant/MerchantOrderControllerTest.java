package com.outloob.order_service.controller.merchant;

import com.outloob.order_service.client.RestaurantClient;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.entity.PaymentMethod;
import com.outloob.order_service.event.OrderEventPublisher;
import com.outloob.order_service.exception.RestaurantServiceUnavailableException;
import com.outloob.order_service.mapper.OrderMapper;
import com.outloob.order_service.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Runs the real service and database; only restaurant-service and the publisher are replaced. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MerchantOrderControllerTest {

    private final UUID ownerId = UUID.randomUUID();
    private final UUID restaurantId = UUID.randomUUID();

    @Autowired
    private MockMvc mvc;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OrderMapper orderMapper;

    @MockitoBean
    private RestaurantClient restaurantClient;

    @MockitoBean
    private OrderEventPublisher eventPublisher;

    @BeforeEach
    void owner() {
        when(restaurantClient.isOwner(restaurantId, ownerId)).thenReturn(true);
    }

    @Test
    void movesAnOrderFromPlacedToReady() throws Exception {
        UUID id = save(OrderStatus.PLACED);

        mvc.perform(action(id, "accept"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(id.toString()))
                .andExpect(jsonPath("$.data.status").value("RESTAURANT_ACCEPTED"));
        mvc.perform(action(id, "preparing"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PREPARING"));
        mvc.perform(action(id, "ready"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("READY_FOR_PICKUP"));

        assertThat(statusOf(id)).isEqualTo(OrderStatus.READY_FOR_PICKUP);
    }

    @Test
    void rejectsAnOrder() throws Exception {
        UUID id = save(OrderStatus.PLACED);

        mvc.perform(reject(id, "{\"reason\":\"CLOSED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));
        assertThat(statusOf(id)).isEqualTo(OrderStatus.REJECTED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"reason\":null}", "{\"reason\":\"BORED\"}", ""})
    void rejectNeedsAKnownReason(String body) throws Exception {
        UUID id = save(OrderStatus.PLACED);

        mvc.perform(reject(id, body)).andExpect(status().isBadRequest());
        assertThat(statusOf(id)).isEqualTo(OrderStatus.PLACED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"accept", "reject", "preparing", "ready"})
    void everyActionReportsTheSameErrors(String action) throws Exception {
        UUID id = save(OrderStatus.PENDING_PAYMENT);

        mvc.perform(request(id, action, ownerId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ILLEGAL_ORDER_TRANSITION"));
        mvc.perform(request(id, action, null))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(request(id, action, UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));
        mvc.perform(request(UUID.randomUUID(), action, ownerId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_FOUND"));

        when(restaurantClient.isOwner(any(), any())).thenThrow(new RestaurantServiceUnavailableException());
        mvc.perform(request(id, action, ownerId))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("RESTAURANT_SERVICE_UNAVAILABLE"));

        assertThat(statusOf(id)).isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    void idsMustBeUuids() throws Exception {
        mvc.perform(post("/api/v1/merchant/orders/12/accept").header("X-User-Id", ownerId))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/merchant/orders/{id}/accept", UUID.randomUUID()).header("X-User-Id", "me"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listsOpenOrdersByDefault() throws Exception {
        UUID placed = save(OrderStatus.PLACED);
        save(OrderStatus.REJECTED);
        save(OrderStatus.PENDING_PAYMENT);

        mvc.perform(list("").header("X-User-Id", ownerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(placed.toString()))
                .andExpect(jsonPath("$.data.content[0].total").value(32000))
                .andExpect(jsonPath("$.data.content[0].items[0].name").value("Burger"))
                .andExpect(jsonPath("$.data.content[0].items[0].quantity").value(2))
                .andExpect(jsonPath("$.data.content[0].customerId").doesNotExist())
                .andExpect(jsonPath("$.data.pagination.pageNumber").value(0))
                .andExpect(jsonPath("$.data.pagination.pageSize").value(20))
                .andExpect(jsonPath("$.data.pagination.totalElements").value(1))
                .andExpect(jsonPath("$.data.pagination.isLast").value(true));
    }

    @Test
    void filtersByStatusAndPage() throws Exception {
        save(OrderStatus.PLACED);
        save(OrderStatus.PLACED);
        save(OrderStatus.REJECTED);

        mvc.perform(list("?status=PLACED,REJECTED&page=1&size=2").header("X-User-Id", ownerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.pagination.totalElements").value(3));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?status=COOKING", "?status=PENDING_PAYMENT", "?status=PLACED,FAILED",
            "?page=-1", "?page=2147483647", "?size=0", "?size=101", "?page=x"})
    void listRefusesBadParameters(String query) throws Exception {
        mvc.perform(list(query).header("X-User-Id", ownerId)).andExpect(status().isBadRequest());
    }

    @Test
    void badPageSizeNamesTheParameter() throws Exception {
        mvc.perform(list("?size=101").header("X-User-Id", ownerId))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("size"));
    }

    @Test
    void listReportsTheOtherErrors() throws Exception {
        mvc.perform(list("")).andExpect(status().isUnauthorized());
        mvc.perform(list("").header("X-User-Id", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESTAURANT_NOT_FOUND"));

        when(restaurantClient.isOwner(any(), any())).thenThrow(new RestaurantServiceUnavailableException());
        mvc.perform(list("").header("X-User-Id", ownerId)).andExpect(status().isServiceUnavailable());
    }

    private MockHttpServletRequestBuilder list(String query) {
        return get("/api/v1/merchant/restaurants/" + restaurantId + "/orders" + query);
    }

    private MockHttpServletRequestBuilder action(UUID id, String action) {
        return request(id, action, ownerId);
    }

    private MockHttpServletRequestBuilder reject(UUID id, String body) {
        return post("/api/v1/merchant/orders/{id}/reject", id)
                .header("X-User-Id", ownerId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    /** The body is only read by reject. */
    private static MockHttpServletRequestBuilder request(UUID id, String action, UUID userId) {
        MockHttpServletRequestBuilder request = post("/api/v1/merchant/orders/{id}/{action}", id, action)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"TOO_BUSY\"}");
        return userId == null ? request : request.header("X-User-Id", userId);
    }

    private OrderStatus statusOf(UUID id) {
        return orderRepository.findById(id).orElseThrow().getStatus();
    }

    private UUID save(OrderStatus status) {
        Order order = orderMapper.createOrder(UUID.randomUUID(), restaurantId, PaymentMethod.CARD);
        orderMapper.addItem(order, orderMapper.createItem(UUID.randomUUID(), "Burger", 15000L, 2));
        orderMapper.applyDeliveryFee(order, 2000L);
        if (status != OrderStatus.PENDING_PAYMENT) {
            orderMapper.transitionTo(order, OrderStatus.PLACED);
            orderMapper.transitionTo(order, status);
        }
        return orderRepository.saveAndFlush(order).getId();
    }
}
