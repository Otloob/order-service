package com.outloob.order_service.outbox;

import com.outloob.order_service.event.OrderEventType;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Sends through a real Kafka broker that runs inside the test. */
@SpringBootTest
@ActiveProfiles("test")
@EmbeddedKafka(topics = "order.events", partitions = 3, bootstrapServersProperty = "spring.kafka.bootstrap-servers")
class OutboxKafkaTest {

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private OutboxRelay outboxRelay;

    @Autowired
    private EmbeddedKafkaBroker broker;

    @Test
    void eventsOfOneOrderArriveOnceAndInOrder() {
        outboxEventRepository.deleteAll();
        UUID orderId = UUID.randomUUID();
        outboxEventRepository.save(new OutboxEvent(orderId, OrderEventType.ORDER_ACCEPTED, "{\"n\":1}"));
        outboxEventRepository.save(new OutboxEvent(orderId, OrderEventType.ORDER_PREPARING, "{\"n\":2}"));
        outboxEventRepository.save(new OutboxEvent(orderId, OrderEventType.ORDER_READY, "{\"n\":3}"));

        outboxRelay.sendWaitingEvents();
        outboxRelay.sendWaitingEvents();

        try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
                KafkaTestUtils.consumerProps(broker, "test", false),
                new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            broker.consumeFromAnEmbeddedTopic(consumer, "order.events");
            List<ConsumerRecord<String, String>> records = new ArrayList<>();
            KafkaTestUtils.getRecords(consumer, Duration.ofSeconds(10), 3).forEach(records::add);
            consumer.poll(Duration.ofSeconds(1)).forEach(records::add);

            assertThat(records).extracting(ConsumerRecord::value)
                    .containsExactly("{\"n\":1}", "{\"n\":2}", "{\"n\":3}");
            assertThat(records).extracting(ConsumerRecord::key).containsOnly(orderId.toString());
        }
        assertThat(outboxEventRepository.findAll()).allSatisfy(
                event -> assertThat(event.getPublishedAt()).isNotNull());
    }
}
