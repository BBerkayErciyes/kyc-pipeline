package core_backend;

import core_backend.repository.KycDocumentRepository;
import core_backend.support.ApiClient;
import core_backend.support.PostgresTest;
import core_backend.support.TestImages;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Port 1 refuses connections, so every publish fails. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "RABBITMQ_URL=amqp://localhost:1")
class BrokerUnavailableIT extends PostgresTest {

    @LocalServerPort
    int port;
    @Autowired
    KycDocumentRepository documents;
    @Autowired
    CircuitBreakerRegistry breakers;

    @Test
    void returns503AndLeavesNothingBehindAndOpensBreaker() throws Exception {
        ApiClient api = new ApiClient(port);
        String token = api.registerUser();
        CircuitBreaker breaker = breakers.circuitBreaker("rabbitmqBreaker");
        long rowsBefore = documents.count();
        List<Path> filesBefore = storedFiles();

        // Validation errors must not count as broker failures.
        for (int i = 0; i < 6; i++) {
            assertThat(api.upload(token, "id.png", "text".getBytes(StandardCharsets.UTF_8))
                    .getStatusCode().value()).isEqualTo(415);
        }
        assertThat(breaker.getMetrics().getNumberOfBufferedCalls()).isZero();

        // The window of 5 comes from application.yml, so this also proves the settings are applied.
        for (int i = 0; i < 5; i++) {
            assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
            assertThat(api.upload(token, "id.png", TestImages.png()).getStatusCode().value()).isEqualTo(503);
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(api.upload(token, "id.png", TestImages.png()).getStatusCode().value()).isEqualTo(503);

        assertThat(documents.count()).isEqualTo(rowsBefore);
        assertThat(storedFiles()).isEqualTo(filesBefore);
    }

    private static List<Path> storedFiles() throws IOException {
        try (Stream<Path> files = Files.list(STORAGE_ROOT)) {
            return files.sorted().toList();
        }
    }
}
