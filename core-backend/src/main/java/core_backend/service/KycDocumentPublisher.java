package core_backend.service;

import core_backend.config.RabbitMQConfig;
import core_backend.entity.KycDocument;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Publishes OCR requests. This is a separate bean so that the circuit breaker proxy
 * covers only the broker call, not file or database errors.
 */
@Component
@RequiredArgsConstructor
public class KycDocumentPublisher {

    private final RabbitTemplate rabbitTemplate;

    @CircuitBreaker(name = "rabbitmqBreaker")
    public void publish(KycDocument document) {
        Map<String, String> message = new HashMap<>();
        message.put("documentId", document.getId().toString());
        message.put("filePath", document.getFilePath());
        rabbitTemplate.convertAndSend(RabbitMQConfig.REQUEST_QUEUE, message);
    }
}
