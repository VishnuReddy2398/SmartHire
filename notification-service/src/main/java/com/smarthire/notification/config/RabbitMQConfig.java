package com.smarthire.notification.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class RabbitMQConfig {

    @Value("${rabbitmq.exchanges.direct:notification.direct}")
    private String directExchangeName;

    @Value("${rabbitmq.exchanges.dlx:notification.dlx}")
    private String dlxExchangeName;

    @Value("${rabbitmq.queues.email:email.queue}")
    private String emailQueueName;

    @Value("${rabbitmq.queues.inapp:inapp.queue}")
    private String inappQueueName;

    @Value("${rabbitmq.queues.dlq:notification.dlq}")
    private String dlqName;

    @Value("${rabbitmq.routing-keys.email:email.send}")
    private String emailRoutingKey;

    @Value("${rabbitmq.routing-keys.inapp:inapp.send}")
    private String inappRoutingKey;

    @Bean
    public DirectExchange directExchange() {
        return new DirectExchange(directExchangeName, true, false);
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(dlxExchangeName, true, false);
    }

    @Bean
    public Queue deadLetterQueue() {
        return QueueBuilder.durable(dlqName).build();
    }

    @Bean
    public Binding dlqBinding() {
        return BindingBuilder.bind(deadLetterQueue()).to(deadLetterExchange()).with("dlq.routing.key");
    }

    @Bean
    public Queue emailQueue() {
        Map<String, Object> args = new HashMap<>();
        args.put("x-dead-letter-exchange", dlxExchangeName);
        args.put("x-dead-letter-routing-key", "dlq.routing.key");
        args.put("x-message-ttl", 86400000); // 24 hours TTL
        return new Queue(emailQueueName, true, false, false, args);
    }

    @Bean
    public Queue inappQueue() {
        return QueueBuilder.durable(inappQueueName).build();
    }

    @Bean
    public Binding emailBinding() {
        return BindingBuilder.bind(emailQueue()).to(directExchange()).with(emailRoutingKey);
    }

    @Bean
    public Binding inappBinding() {
        return BindingBuilder.bind(inappQueue()).to(directExchange()).with(inappRoutingKey);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(jsonMessageConverter());
        return template;
    }
}
