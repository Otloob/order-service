package com.outloob.order_service.listener.delivery;

import com.outloob.order_service.service.DeliveryEventService;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Failed events are handled in {@code KafkaConsumerConfig}. */
@Component
@RequiredArgsConstructor
public class DeliveryEventListener {

    private final DeliveryEventService deliveryEventService;
    private final JsonMapper jsonMapper;

    @KafkaListener(topics = "${order.kafka.delivery-topic}")
    public void onMessage(String message) {
        deliveryEventService.handle(read(message));
    }

    private DeliveryEvent read(String message) {
        DeliveryEvent event;
        try {
            event = jsonMapper.readValue(message, DeliveryEvent.class);
        } catch (JacksonException ex) {
            throw new InvalidDeliveryEventException("The message is not a readable delivery event", ex);
        }
        if (event == null || event.type() == null) {
            throw new InvalidDeliveryEventException("The event has no type");
        }
        return event;
    }
}
