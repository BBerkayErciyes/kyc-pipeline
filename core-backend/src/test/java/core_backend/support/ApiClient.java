package core_backend.support;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.UUID;

/** Calls the running application over HTTP, as a client would. */
public class ApiClient {

    private static final String API = "/api/v1";
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT = new ParameterizedTypeReference<>() {
    };

    private final RestClient http;

    public ApiClient(int port) {
        this.http = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
                })
                .build();
    }

    /** Registers a new synthetic user and returns the user's token. */
    public String registerUser() {
        return registerUser("user-" + UUID.randomUUID() + "@example.com");
    }

    public String registerUser(String email) {
        Map<String, Object> body = http.post().uri(API + "/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", email, "password", UUID.randomUUID().toString()))
                .retrieve().body(JSON_OBJECT);
        return (String) body.get("token");
    }

    public <T> ResponseEntity<T> get(String token, String path, Class<T> type) {
        return getAbsolute(token, API + path, type);
    }

    /** For paths outside the API, such as the actuator. */
    public <T> ResponseEntity<T> getAbsolute(String token, String path, Class<T> type) {
        return http.get().uri(path)
                .headers(headers -> authenticate(headers, token))
                .retrieve().toEntity(type);
    }

    public ResponseEntity<String> post(String token, String path, Object body) {
        return http.post().uri(API + path)
                .headers(headers -> authenticate(headers, token))
                .contentType(MediaType.APPLICATION_JSON).body(body)
                .retrieve().toEntity(String.class);
    }

    private static void authenticate(HttpHeaders headers, String token) {
        if (token != null) {
            headers.setBearerAuth(token);
        }
    }

    public ResponseEntity<Map<String, Object>> upload(String token, String filename, byte[] content) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new ByteArrayResource(content) {
            @Override
            public String getFilename() {
                return filename;
            }
        });
        return http.post().uri(API + "/kyc/upload")
                .headers(headers -> headers.setBearerAuth(token))
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(form)
                .retrieve().toEntity(JSON_OBJECT);
    }
}
