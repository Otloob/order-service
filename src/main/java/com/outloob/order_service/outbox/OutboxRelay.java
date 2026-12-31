package com.outloob.order_service.outbox;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Sends waiting events to Kafka. An event can be sent twice, for example after a
 * crash, so consumers must ignore an {@code eventId} they have already handled.
 */
@Slf4j
@Component
public class OutboxRelay {

    private static final Duration KEEP_PUBLISHED = Duration.ofDays(7);
    private static final long SEND_TIMEOUT_SECONDS = 15;

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final String topic;

    public OutboxRelay(OutboxEventRepository outboxEventRepository,
                       KafkaTemplate<String, String> kafkaTemplate,
                       @Value("${order.kafka.topic}") String topic) {
        this.outboxEventRepository = outboxEventRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
    }

    /** Stops at the first failure so events stay in order. The next run tries again. */
    @Scheduled(fixedDelayString = "${order.outbox.poll-interval-ms}")
    @Transactional
    public void sendWaitingEvents() {
        for (OutboxEvent event : outboxEventRepository.findTop100ByPublishedAtIsNullOrderById()) {
            if (!send(event)) {
                return;
            }
            event.markPublished(Instant.now());
        }
    }

    @Scheduled(cron = "${order.outbox.cleanup-cron}")
    @Transactional
    public void deleteOldEvents() {
        int deleted = outboxEventRepository.deletePublishedBefore(Instant.now().minus(KEEP_PUBLISHED));
        log.info("Deleted {} old events from the outbox", deleted);
    }

    private boolean send(OutboxEvent event) {
        try {
            kafkaTemplate.send(topic, event.getOrderId().toString(), event.getPayload())
                    .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | KafkaException ex) {
            log.warn("Could not send event, will try again: outboxId={} type={} orderId={} reason={}",
                    event.getId(), event.getEventType(), event.getOrderId(), ex.getMessage());
        }
        return false;
    }
}
