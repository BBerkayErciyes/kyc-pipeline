package core_backend;

import core_backend.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityIT extends IntegrationTest {

    @Test
    void failedLoginReturns401() {
        assertThat(api.post(null, "/auth/authenticate", Map.of("email", "nobody@example.com", "password", "wrong"))
                .getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void duplicateAndInvalidRegistrationsAreRejected() {
        String email = UUID.randomUUID() + "@example.com";
        api.registerUser(email);

        assertThat(api.post(null, "/auth/register", Map.of("email", email, "password", "long-enough"))
                .getStatusCode().value()).isEqualTo(409);
        assertThat(api.post(null, "/auth/register", Map.of("email", "no-email", "password", "x"))
                .getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void invalidTokenIsTreatedAsAnonymous() {
        assertThat(api.get("not-a-token", "/kyc/my-documents", String.class).getStatusCode().value()).isEqualTo(401);
        assertThat(api.get(null, "/auth/me", String.class).getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void meReturnsTheSignedInUserWithoutSecrets() {
        String email = UUID.randomUUID() + "@example.com";

        String body = api.get(api.registerUser(email), "/auth/me", String.class).getBody();

        assertThat(JsonMapper.shared().readValue(body, Map.class)).isEqualTo(Map.of("email", email, "role", "USER"));
    }

    @Test
    void onlyHealthIsPublic() {
        assertThat(api.getAbsolute(null, "/actuator/health", String.class).getStatusCode().value()).isEqualTo(200);
        assertThat(api.getAbsolute(token, "/actuator/metrics", String.class).getStatusCode().value()).isEqualTo(403);
    }
}
