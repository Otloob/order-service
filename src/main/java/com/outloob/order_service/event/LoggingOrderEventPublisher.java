package com.outloob.order_service.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Only logs events. To be replaced by the Kafka publisher. */
@Slf4j
@Component
public class LoggingOrderEventPublisher implements OrderEventPublisher {

    @Override
    public void publish(OrderEvent event) {
        log.info("Order event (not sent to Kafka yet): type={} orderId={} status={}",
                event.type(), event.orderId(), event.status());
    }
}
