package com.outloob.order_service.outbox;

import com.outloob.order_service.event.OrderEventType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class OutboxRelayTest {

    private static final String TOPIC = "order.events";

    private final OutboxEventRepository repository = mock(OutboxEventRepository.class);
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final OutboxRelay relay = new OutboxRelay(repository, kafka, TOPIC);

    private final OutboxEvent first = new OutboxEvent(UUID.randomUUID(), OrderEventType.ORDER_ACCEPTED, "first");
    private final OutboxEvent second = new OutboxEvent(UUID.randomUUID(), OrderEventType.ORDER_REJECTED, "second");

    @BeforeEach
    void twoWaitingEvents() {
        when(repository.findTop100ByPublishedAtIsNullOrderById()).thenReturn(List.of(first, second));
        when(kafka.send(any(), any(), any())).thenReturn(CompletableFuture.completedFuture(null));
    }

    @Test
    void sendsInOrderAndMarksAsPublished() {
        relay.sendWaitingEvents();

        InOrder sent = inOrder(kafka);
        sent.verify(kafka).send(TOPIC, first.getOrderId().toString(), "first");
        sent.verify(kafka).send(TOPIC, second.getOrderId().toString(), "second");
        assertThat(first.getPublishedAt()).isNotNull();
        assertThat(second.getPublishedAt()).isNotNull();
    }

    @Test
    void stopsAtAFailureAndSendsItOnTheNextRun() {
        when(kafka.send(TOPIC, first.getOrderId().toString(), "first"))
                .thenThrow(new KafkaException("no broker"))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("not confirmed")))
                .thenReturn(CompletableFuture.completedFuture(null));

        relay.sendWaitingEvents();
        relay.sendWaitingEvents();
        assertThat(first.getPublishedAt()).isNull();
        assertThat(second.getPublishedAt()).isNull();
        verify(kafka, never()).send(TOPIC, second.getOrderId().toString(), "second");

        relay.sendWaitingEvents();
        assertThat(first.getPublishedAt()).isNotNull();
        assertThat(second.getPublishedAt()).isNotNull();
    }
}
