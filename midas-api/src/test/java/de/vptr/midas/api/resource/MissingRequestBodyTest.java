package de.vptr.midas.api.resource;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import de.vptr.midas.api.util.TestUtil;
import io.quarkus.test.junit.QuarkusTest;

/** Every operation of the committed contract that takes a body refuses a request without one (#193). */
@QuarkusTest
class MissingRequestBodyTest {

    private static final String MESSAGE = "Request body is required";

    private static final String UNKNOWN_ID = "01AN4Z07BY79KA1307SR9X4MZZ";

    static Stream<Arguments> operationsWithBody() throws IOException {
        final var paths = new ObjectMapper(new YAMLFactory()).readTree(Files.readString(Path.of("openapi.yaml")));
        return paths.get("paths").properties().stream()
                .flatMap(path -> path.getValue().properties().stream()
                        .filter(operation -> operation.getValue().has("requestBody"))
                        .map(operation -> Arguments.of(operation.getKey(), path.getKey(),
                                operation.getValue().get("requestBody").path("required").asBoolean())));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("operationsWithBody")
    void missingBodyIsRefused(final String method, final String path, final boolean required) {
        final var url = path.replaceAll("\\{[^}]+\\}", UNKNOWN_ID);
        for (final var request : List.of(TestUtil.authenticatedJsonRequest().body("null"),
                TestUtil.authenticatedJsonRequest())) {
            final var response = request.when().request(method, url);
            assertAll(() -> assertEquals(422, response.statusCode(), response.asString()),
                    () -> assertEquals(MESSAGE, response.jsonPath().getString("message")));
        }
        assertTrue(required, "requestBody is not declared required");
    }

    @Test
    void roleCheckComesFirst() {
        TestUtil.authenticatedGuestJsonRequest().body("null").when().post("/api/v1/posts").then().statusCode(403);
    }
}
