package com.relayforge.worker.listener;

import com.relayforge.worker.config.RabbitMqConfig;
import com.relayforge.worker.dto.DeliveryMessage;
import com.relayforge.worker.service.DeliveryProcessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class DeliveryListener {

    private static final Logger log = LoggerFactory.getLogger(DeliveryListener.class);

    private final DeliveryProcessor deliveryProcessor;

    public DeliveryListener(DeliveryProcessor deliveryProcessor) {
        this.deliveryProcessor = deliveryProcessor;
    }

    @RabbitListener(queues = RabbitMqConfig.DELIVERY_QUEUE)
    public void onDeliveryMessage(DeliveryMessage message) {
        log.info("delivery_received attemptId={} eventId={} endpointId={} eventType={}",
                message.attemptId(), message.eventId(), message.endpointId(), message.eventType());
        deliveryProcessor.process(message);
    }
}
