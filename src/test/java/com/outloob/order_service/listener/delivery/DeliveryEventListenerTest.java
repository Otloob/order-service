package com.outloob.order_service.listener.delivery;

import com.outloob.order_service.entity.Order;
import com.outloob.order_service.entity.OrderStatus;
import com.outloob.order_service.entity.PaymentMethod;
import com.outloob.order_service.mapper.OrderMapper;
import com.outloob.order_service.outbox.OutboxEvent;
import com.outloob.order_service.outbox.OutboxEventRepository;
import com.outloob.order_service.repository.OrderRepository;
import com.outloob.order_service.service.DeliveryEventService;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Reads from a real Kafka broker that runs inside the test. */
@SpringBootTest(properties = "spring.kafka.listener.auto-startup=true")
@ActiveProfiles("test")
@EmbeddedKafka(topics = {"delivery.events", "delivery.events.dlq"}, partitions = 1,
        bootstrapServersProperty = "spring.kafka.bootstrap-servers")
class DeliveryEventListenerTest {

    private static final String TOPIC = "delivery.events";

    private final UUID driverId = UUID.randomUUID();

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private OrderMapper orderMapper;

    @Autowired
    private EmbeddedKafkaBroker broker;

    @MockitoSpyBean
    private DeliveryEventService deliveryEventService;

    @Test
    void deliversAnOrderAndIgnoresRepeats() {
        UUID id = save(OrderStatus.READY_FOR_PICKUP);

        for (int i = 0; i < 2; i++) {
            send("DRIVER_ASSIGNED", id);
            send("PICKED_UP", id);
            send("DELIVERED", id);
        }
        verify(deliveryEventService, timeout(20_000).times(6)).handle(argThat(e -> id.equals(e.orderId())));
        waitUntil(() -> statusOf(id) == OrderStatus.DELIVERED);

        assertThat(orderRepository.findById(id).orElseThrow().getDriverId()).isEqualTo(driverId);
        assertThat(outboxEventRepository.findAll()).filteredOn(e -> e.getOrderId().equals(id))
                .extracting(OutboxEvent::getEventType).hasToString("[ORDER_DELIVERED]");
    }

    @Test
    void readsTheFormatDeliveryServiceSendsToday() {
        UUID id = save(OrderStatus.RESTAURANT_ACCEPTED);

        kafka.send(TOPIC, "key", """
                {"eventType":"DRIVER_ASSIGNED","deliveryId":"%s","orderId":"%s","restaurantId":"%s",
                 "occurredAt":"2026-12-28T12:00:00.123456789Z","driverId":"%s","offerId":"%s","messageId":"%s"}"""
                .formatted(UUID.randomUUID(), id, UUID.randomUUID(), driverId, UUID.randomUUID(), UUID.randomUUID()));

        waitUntil(() -> driverId.equals(orderRepository.findById(id).orElseThrow().getDriverId()));
    }

    @Test
    void earlyPickUpSucceedsWhenTheFoodIsReadyInTime() {
        UUID id = save(OrderStatus.PREPARING);
        send("PICKED_UP", id);
        verify(deliveryEventService, timeout(20_000).atLeastOnce()).handle(argThat(e -> id.equals(e.orderId())));

        moveTo(id, OrderStatus.READY_FOR_PICKUP);

        waitUntil(() -> statusOf(id) == OrderStatus.PICKED_UP);
    }

    @Test
    void databaseProblemsAreRetriedUntilTheyAreGone() {
        UUID id = save(OrderStatus.READY_FOR_PICKUP);
        doThrow(new DataAccessResourceFailureException("db down"))
                .doThrow(new DataAccessResourceFailureException("db down"))
                .doCallRealMethod()
                .when(deliveryEventService).handle(argThat(e -> e != null && id.equals(e.orderId())));

        send("PICKED_UP", id);

        waitUntil(() -> statusOf(id) == OrderStatus.PICKED_UP);
    }

    @Test
    void eventsThatCannotBeHandledGoToTheDeadLetterTopic() {
        UUID preparing = save(OrderStatus.PREPARING);
        UUID rejected = save(OrderStatus.REJECTED);
        UUID unknown = UUID.randomUUID();
        UUID next = save(OrderStatus.READY_FOR_PICKUP);

        kafka.send(TOPIC, "broken", "{not json");
        kafka.send(TOPIC, "untyped", "{}");
        send("PICKED_UP", unknown);
        send("PICKED_UP", rejected);
        send("PICKED_UP", preparing);
        send("PICKED_UP", next);

        // The listener is not blocked: the event after the failed ones is handled.
        waitUntil(() -> statusOf(next) == OrderStatus.PICKED_UP);
        verify(deliveryEventService, times(1)).handle(argThat(e -> unknown.equals(e.orderId())));
        verify(deliveryEventService, times(1)).handle(argThat(e -> rejected.equals(e.orderId())));
        verify(deliveryEventService, times(6)).handle(argThat(e -> preparing.equals(e.orderId())));

        List<ConsumerRecord<String, String>> dead = new ArrayList<>();
        try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
                KafkaTestUtils.consumerProps(broker, "dead-letters", false),
                new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            broker.consumeFromAnEmbeddedTopic(consumer, "delivery.events.dlq");
            KafkaTestUtils.getRecords(consumer, Duration.ofSeconds(10), 5).forEach(dead::add);
        }
        assertThat(dead).extracting(ConsumerRecord::key).containsExactly(
                "broken", "untyped", unknown.toString(), rejected.toString(), preparing.toString());
        assertThat(dead.getFirst().value()).isEqualTo("{not json");
    }

    private void send(String type, UUID orderId) {
        kafka.send(TOPIC, orderId.toString(), """
                {"eventId":"%s","type":"%s","orderId":"%s","driverId":"%s","occurredAt":"2026-12-28T12:00:00Z"}"""
                .formatted(UUID.randomUUID(), type, orderId, driverId));
    }

    private OrderStatus statusOf(UUID id) {
        return orderRepository.findById(id).orElseThrow().getStatus();
    }

    private UUID save(OrderStatus status) {
        Order order = orderMapper.createOrder(UUID.randomUUID(), UUID.randomUUID(), PaymentMethod.CARD);
        orderMapper.transitionTo(order, OrderStatus.PLACED);
        if (status == OrderStatus.REJECTED) {
            orderMapper.transitionTo(order, status);
        } else {
            for (OrderStatus next : List.of(OrderStatus.RESTAURANT_ACCEPTED, OrderStatus.PREPARING,
                    OrderStatus.READY_FOR_PICKUP)) {
                if (order.getStatus() != status) {
                    orderMapper.transitionTo(order, next);
                }
            }
        }
        order.getHistory().clear();
        return orderRepository.saveAndFlush(order).getId();
    }

    private void moveTo(UUID id, OrderStatus status) {
        Order order = orderRepository.findById(id).orElseThrow();
        order.setStatus(status);
        orderRepository.saveAndFlush(order);
    }

    private static void waitUntil(BooleanSupplier condition) {
        long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("timed out").isLessThan(end);
            try {
                Thread.sleep(100);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(ex);
            }
        }
    }
}
