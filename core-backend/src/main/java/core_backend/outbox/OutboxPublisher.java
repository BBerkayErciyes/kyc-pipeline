package core_backend.outbox;

import core_backend.messaging.ConfirmingPublisher;
import core_backend.messaging.Topology;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/** A separate bean, because the circuit breaker only applies to calls through the Spring proxy. */
@Component
@RequiredArgsConstructor
public class OutboxPublisher {

    private final ConfirmingPublisher publisher;

    @CircuitBreaker(name = "rabbitmqBreaker")
    public void publish(OutboxEvent event) {
        publisher.send(Topology.EXCHANGE, Topology.routingKey(event.getType()),
                event.getPayload().getBytes(StandardCharsets.UTF_8), 1);
    }
}
