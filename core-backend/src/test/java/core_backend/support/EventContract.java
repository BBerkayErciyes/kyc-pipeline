package core_backend.support;

import com.networknt.schema.InputFormat;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Checks events against the schema that the worker's tests use as well. */
public final class EventContract {

    private static final JsonSchema SCHEMA = load();

    private EventContract() {
    }

    public static void assertValid(String event) {
        assertThat(SCHEMA.validate(event, InputFormat.JSON,
                context -> context.getExecutionConfig().setFormatAssertionsEnabled(true))).isEmpty();
    }

    private static JsonSchema load() {
        try {
            String schema = Files.readString(Path.of("../contracts/events.v1.schema.json"));
            return JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(schema);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
