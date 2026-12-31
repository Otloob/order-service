package com.outloob.order_service.outbox;

import com.outloob.order_service.client.RestaurantClient;
import com.outloob.order_service.dto.merchant.RejectReason;
import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.entity.PaymentMethod;
import com.outloob.order_service.event.OrderEvent;
import com.outloob.order_service.event.OrderEventPublisher;
import com.outloob.order_service.event.OrderEventType;
import com.outloob.order_service.exception.IllegalOrderTransitionException;
import com.outloob.order_service.mapper.OrderMapper;
import com.outloob.order_service.repository.OrderRepository;
import com.outloob.order_service.service.MerchantOrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/** The order change and its event are saved together, or not at all. */
@SpringBootTest
@ActiveProfiles("test")
class OrderOutboxTest {

    private final UUID ownerId = UUID.randomUUID();

    @Autowired
    private MerchantOrderService merchantOrderService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private OrderEventPublisher eventPublisher;

    @Autowired
    private OutboxRelay outboxRelay;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoSpyBean
    private OrderMapper orderMapper;

    @MockitoBean
    private RestaurantClient restaurantClient;

    private Order order;

    @BeforeEach
    void placedOrder() {
        outboxEventRepository.deleteAll();
        Order placed = orderMapper.createOrder(UUID.randomUUID(), UUID.randomUUID(), PaymentMethod.CARD);
        orderMapper.addItem(placed, orderMapper.createItem(UUID.randomUUID(), "Burger", 15000L, 2));
        orderMapper.transitionTo(placed, OrderStatus.PLACED);
        placed.setPaymentId("pay_91x");
        order = orderRepository.saveAndFlush(placed);
        when(restaurantClient.isOwner(order.getRestaurantId(), ownerId)).thenReturn(true);
    }

    @Test
    void savesOneWaitingEventWithTheOrderChange() {
        merchantOrderService.reject(order.getId(), ownerId, RejectReason.CLOSED);

        assertThat(outboxEventRepository.findAll()).singleElement().satisfies(event -> {
            assertThat(event.getOrderId()).isEqualTo(order.getId());
            assertThat(event.getEventType()).isEqualTo(OrderEventType.ORDER_REJECTED);
            assertThat(event.getPublishedAt()).isNull();

            JsonNode json = jsonMapper.readTree(event.getPayload());
            assertThat(json.get("eventId").asString()).isNotBlank();
            assertThat(json.get("type").asString()).isEqualTo("ORDER_REJECTED");
            assertThat(json.get("orderId").asString()).isEqualTo(order.getId().toString());
            assertThat(json.get("userId").asString()).isEqualTo(order.getCustomerId().toString());
            assertThat(json.get("restaurantId").asString()).isEqualTo(order.getRestaurantId().toString());
            assertThat(json.get("status").asString()).isEqualTo("REJECTED");
            assertThat(json.get("total").asLong()).isEqualTo(30000L);
            assertThat(json.get("paymentId").asString()).isEqualTo("pay_91x");
            assertThat(Instant.parse(json.get("occurredAt").asString())).isBeforeOrEqualTo(Instant.now());
        });
    }

    @Test
    void repeatedActionSavesNoSecondEvent() {
        merchantOrderService.accept(order.getId(), ownerId);
        merchantOrderService.accept(order.getId(), ownerId);

        assertThat(outboxEventRepository.count()).isEqualTo(1);
    }

    @Test
    void refusedMoveSavesNoEvent() {
        assertThatThrownBy(() -> merchantOrderService.markReady(order.getId(), ownerId))
                .isInstanceOf(IllegalOrderTransitionException.class);

        assertThat(outboxEventRepository.count()).isZero();
    }

    @Test
    void eventIsRolledBackWhenSomeoneElseChangedTheOrderFirst() {
        TransactionTemplate otherRequest = new TransactionTemplate(transactionManager);
        otherRequest.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        doAnswer(call -> {
            otherRequest.executeWithoutResult(tx -> jdbcTemplate.update(
                    "update orders set version = version + 1 where id = ?", order.getId()));
            return call.callRealMethod();
        }).when(orderMapper).transitionTo(any(), eq(OrderStatus.RESTAURANT_ACCEPTED), any(), any(), any(), any());

        assertThatThrownBy(() -> merchantOrderService.accept(order.getId(), ownerId))
                .isInstanceOf(OptimisticLockingFailureException.class);

        assertThat(outboxEventRepository.count()).isZero();
        assertThat(orderRepository.findById(order.getId()).orElseThrow().getStatus()).isEqualTo(OrderStatus.PLACED);
    }

    @Test
    void publishingOutsideATransactionFails() {
        OrderEvent event = OrderEvent.of(OrderEventType.ORDER_PLACED, order);

        assertThatThrownBy(() -> eventPublisher.publish(event)).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void cleanUpDeletesOnlyOldSentEvents() {
        OutboxEvent waiting = outboxEventRepository.save(event());
        OutboxEvent sentToday = event();
        sentToday.markPublished(Instant.now());
        outboxEventRepository.save(sentToday);
        OutboxEvent sentLongAgo = event();
        sentLongAgo.markPublished(Instant.now().minus(Duration.ofDays(8)));
        outboxEventRepository.save(sentLongAgo);

        outboxRelay.deleteOldEvents();

        assertThat(outboxEventRepository.findAll()).extracting(OutboxEvent::getId)
                .containsExactlyInAnyOrder(waiting.getId(), sentToday.getId());
    }

    private OutboxEvent event() {
        return new OutboxEvent(order.getId(), OrderEventType.ORDER_ACCEPTED, "{}");
    }
}
