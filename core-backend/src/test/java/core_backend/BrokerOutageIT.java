package core_backend;

import core_backend.config.RabbitMQConfig;
import core_backend.support.IntegrationTest;
import core_backend.support.TestImages;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Freezes the broker container, so connections hang the way they do in a network outage. */
class BrokerOutageIT extends IntegrationTest {

    @Autowired
    CircuitBreakerRegistry breakers;

    @Test
    void uploadsSurviveAnOutageAndAreDeliveredAfterwards() {
        // Read from application.yml. The library default would be 100.
        CircuitBreaker breaker = breakers.circuitBreaker("rabbitmqBreaker");
        assertThat(breaker.getCircuitBreakerConfig().getSlidingWindowSize()).isEqualTo(5);

        Set<String> uploaded = new HashSet<>();
        RABBIT.getDockerClient().pauseContainerCmd(RABBIT.getContainerId()).exec();
        try {
            for (int i = 0; i < 3; i++) {
                var response = api.upload(token, "id.png", TestImages.png());
                assertThat(response.getStatusCode().value()).isEqualTo(200);
                uploaded.add((String) response.getBody().get("documentId"));
            }
            await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                    assertThat(breaker.getMetrics().getNumberOfFailedCalls()).isPositive());
            assertThat(outbox.countBySentAtIsNull()).isGreaterThanOrEqualTo(3);
        } finally {
            RABBIT.getDockerClient().unpauseContainerCmd(RABBIT.getContainerId()).exec();
        }

        await().atMost(Duration.ofSeconds(30)).until(() -> outbox.countBySentAtIsNull() == 0);
        Set<String> delivered = new HashSet<>();
        Message message;
        while ((message = rabbit.receive(RabbitMQConfig.REQUEST_QUEUE, 1000)) != null) {
            String body = new String(message.getBody(), StandardCharsets.UTF_8);
            uploaded.stream().filter(body::contains).forEach(delivered::add);
        }
        assertThat(delivered).isEqualTo(uploaded);
    }
}
