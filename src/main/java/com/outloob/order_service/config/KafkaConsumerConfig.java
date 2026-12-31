package com.outloob.order_service.config;

import com.outloob.order_service.listener.delivery.InvalidDeliveryEventException;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.FixedBackOff;

/** What happens when a Kafka message cannot be handled. */
@Slf4j
@Configuration
public class KafkaConsumerConfig {

    private static final long RETRY_DELAY_MS = 2_000;
    private static final long MAX_RETRIES = 5;

    /**
     * Invalid events go straight to the dead-letter topic, others after a few tries.
     * While the database is down it keeps trying, so no event is skipped.
     */
    @Bean
    public DefaultErrorHandler kafkaErrorHandler(
            KafkaTemplate<String, String> kafkaTemplate,
            @Value("${order.kafka.delivery-dead-letter-topic}") String deadLetterTopic) {
        DeadLetterPublishingRecoverer deadLetters = new DeadLetterPublishingRecoverer(
                kafkaTemplate, (message, ex) -> new TopicPartition(deadLetterTopic, -1));

        DefaultErrorHandler errorHandler = new DefaultErrorHandler((message, ex) -> {
            log.error("Moving message to {}: topic={} partition={} offset={} key={} reason={}",
                    deadLetterTopic, message.topic(), message.partition(), message.offset(), message.key(),
                    rootMessage(ex));
            deadLetters.accept(message, ex);
        }, new FixedBackOff(RETRY_DELAY_MS, MAX_RETRIES));
        errorHandler.addNotRetryableExceptions(InvalidDeliveryEventException.class);
        errorHandler.setBackOffFunction((message, ex) -> isDatabaseProblem(ex) ? retryForever() : null);
        return errorHandler;
    }

    private static BackOff retryForever() {
        return new FixedBackOff(RETRY_DELAY_MS, FixedBackOff.UNLIMITED_ATTEMPTS);
    }

    private static boolean isDatabaseProblem(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof TransientDataAccessException
                    || cause instanceof DataAccessResourceFailureException
                    || cause instanceof CannotCreateTransactionException) {
                return true;
            }
        }
        return false;
    }

    /** The listener's own exception is wrapped by Spring Kafka. */
    private static String rootMessage(Exception ex) {
        return ex.getCause() == null ? ex.getMessage() : ex.getCause().getMessage();
    }
}
