package core_backend.messaging;

import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** RabbitMQ names and declarations. Each consumer declares the queues it reads from. */
@Configuration
@EnableConfigurationProperties(MessagingProperties.class)
@RequiredArgsConstructor
public class Topology {

    public static final String EXCHANGE = "kyc.events";
    public static final String OCR_COMPLETED_QUEUE = "backend.DocumentOcrCompleted";
    public static final String PROCESSING_FAILED_QUEUE = "backend.ProcessingFailed";

    /** Dead-letters a message that keeps crashing the application before it can be handled. */
    private static final int DELIVERY_LIMIT = 5;

    private final MessagingProperties properties;

    public static String routingKey(String eventType) {
        return "kyc." + eventType;
    }

    /** One queue per delay. The delay is in the name, so changing it creates a new queue. */
    public static String retryQueue(String queue, Duration delay) {
        return queue + ".retry." + delay.toMillis();
    }

    public static String deadLetterQueue(String queue) {
        return queue + ".dlq";
    }

    @Bean
    public Declarables kycTopology() {
        TopicExchange exchange = new TopicExchange(EXCHANGE);
        List<Declarable> declarables = new ArrayList<>(List.of(exchange));
        declarables.addAll(consumerQueues(exchange, OCR_COMPLETED_QUEUE, "DocumentOcrCompleted"));
        declarables.addAll(consumerQueues(exchange, PROCESSING_FAILED_QUEUE, "ProcessingFailed"));
        return new Declarables(declarables);
    }

    private List<Declarable> consumerQueues(TopicExchange exchange, String name, String eventType) {
        Queue main = QueueBuilder.durable(name).quorum().deliveryLimit(DELIVERY_LIMIT)
                .deadLetterExchange("").deadLetterRoutingKey(deadLetterQueue(name)).build();
        Binding binding = BindingBuilder.bind(main).to(exchange).with(routingKey(eventType));

        List<Declarable> result = new ArrayList<>(List.of(
                QueueBuilder.durable(deadLetterQueue(name)).build(), main, binding));
        for (Duration delay : properties.retryDelays()) {
            result.add(QueueBuilder.durable(retryQueue(name, delay)).ttl((int) delay.toMillis())
                    .deadLetterExchange("").deadLetterRoutingKey(name).build());
        }
        return result;
    }
}
