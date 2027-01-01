package com.outloob.order_service.outbox;

import com.outloob.order_service.event.OrderEvent;
import com.outloob.order_service.event.OrderEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Saves the event next to the order change. {@link OutboxRelay} sends it to Kafka. */
@Component
@RequiredArgsConstructor
public class OutboxOrderEventPublisher implements OrderEventPublisher {

    private final OutboxEventRepository outboxEventRepository;
    private final JsonMapper jsonMapper;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(OrderEvent event) {
        outboxEventRepository.save(
                new OutboxEvent(event.orderId(), event.type(), jsonMapper.writeValueAsString(event)));
    }
}
