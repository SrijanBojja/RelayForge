package com.relayforge.worker.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMqConfig {

    public static final String EVENTS_EXCHANGE = "relayforge.events";
    public static final String DELIVERY_QUEUE = "relayforge.delivery.queue";
    public static final String DELIVERY_ROUTING_KEY = "delivery.requested";

    public static final String DLX_EXCHANGE = "relayforge.dlx";
    public static final String DELIVERY_DLQ = "relayforge.delivery.dlq";
    public static final String DELIVERY_FAILED_ROUTING_KEY = "delivery.failed";

    @Bean
    public DirectExchange eventsExchange() {
        return new DirectExchange(EVENTS_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DLX_EXCHANGE, true, false);
    }

    @Bean
    public Queue deliveryQueue() {
        return QueueBuilder.durable(DELIVERY_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", DELIVERY_FAILED_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue deliveryDeadLetterQueue() {
        return QueueBuilder.durable(DELIVERY_DLQ).build();
    }

    @Bean
    public Binding deliveryBinding(Queue deliveryQueue, DirectExchange eventsExchange) {
        return BindingBuilder.bind(deliveryQueue)
                .to(eventsExchange)
                .with(DELIVERY_ROUTING_KEY);
    }

    @Bean
    public Binding deadLetterBinding(Queue deliveryDeadLetterQueue, DirectExchange deadLetterExchange) {
        return BindingBuilder.bind(deliveryDeadLetterQueue)
                .to(deadLetterExchange)
                .with(DELIVERY_FAILED_ROUTING_KEY);
    }

    @Bean
    public MessageConverter jacksonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory, MessageConverter jacksonMessageConverter) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(jacksonMessageConverter);
        return template;
    }
}
