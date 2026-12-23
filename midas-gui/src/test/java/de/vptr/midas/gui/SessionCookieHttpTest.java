package de.vptr.midas.gui;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;

/**
 * Pins that {@link SessionCookieHardening} runs for the servlet container's responses, which its unit tests cannot see.
 */
@QuarkusTest
class SessionCookieHttpTest {

    /** The request Vaadin's client starts with. It opens a session and, unlike a page, needs no frontend bundle. */
    @TestHTTPResource("/?v-r=init&location=login")
    URI init;

    @Test
    void sessionCookie_carriesItsAttributes() throws IOException, InterruptedException {
        assertThat(this.sessionCookieAttributes("http")).containsExactly("path=/", "HttpOnly", "SameSite=Lax");
        assertThat(this.sessionCookieAttributes("https")).containsExactly("path=/", "HttpOnly", "SameSite=Lax",
                "Secure");
    }

    /** Returns the attributes of the one session cookie a new client gets, without the cookie's value. */
    private List<String> sessionCookieAttributes(final String forwardedProto) throws IOException, InterruptedException {
        final var request = HttpRequest.newBuilder(this.init).timeout(Duration.ofSeconds(30))
                .header("X-Forwarded-Proto", forwardedProto).build();
        try (var client = HttpClient.newHttpClient()) {
            final var cookies = client.send(request, BodyHandlers.discarding()).headers().allValues("Set-Cookie");
            assertThat(cookies).singleElement().asString().startsWith("JSESSIONID=");
            return Arrays.stream(cookies.get(0).split(";")).skip(1).map(String::strip).toList();
        }
    }
}
