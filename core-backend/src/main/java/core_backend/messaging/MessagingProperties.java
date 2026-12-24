package core_backend.messaging;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/** One delay per retry. After the last one the message is dead-lettered. */
@ConfigurationProperties("app.messaging")
public record MessagingProperties(List<Duration> retryDelays) {
}
