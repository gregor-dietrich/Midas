package de.vptr.midas.gui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.StreamSupport;

import jakarta.annotation.Nullable;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.WrappedSession;

import de.vptr.midas.gui.service.AuthService;
import de.vptr.midas.gui.util.StubBackend;
import de.vptr.midas.gui.view.LoginView;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;

/**
 * Signs in the way a browser does, with the requests Vaadin's client sends, and pins what {@link LoginView} and
 * {@link AuthService} do to the servlet session: each credential check starts with a new ID and closes the other pages,
 * and so does changing one's own password, once the API has accepted it.
 *
 * <p>
 * {@link Page#awaitResult()} polls for the result of a check, as the browser does. No assertion compares session IDs
 * directly, which would print them when it fails.
 */
@QuarkusTest
@QuarkusTestResource(value = StubBackend.class, restrictToAnnotatedClass = true)
@Timeout(60)
class SignInHttpTest {

    private static final String USERNAME = "member";
    private static final String WELCOME = "Welcome, " + USERNAME + "!";
    private static final String AUTH = "/auth";
    private static final String PASSWORD_CHANGE = "/users/me/password";
    private static final String NEW_PASSWORD = "Néw#Secret:1";
    private static final String CHANGED = "Your password has been changed.";

    /** How long a slow check takes: long enough to open another page and click there meanwhile. */
    private static final Duration SLOW = Duration.ofSeconds(2);

    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final ObjectMapper JSON = new ObjectMapper();

    @TestHTTPResource("/")
    URI root;

    @Inject
    LatestSession latestSession;

    @BeforeEach
    void resetBackend() {
        StubBackend.reset();
        // The start page asks who is signed in.
        StubBackend.stub("GET", "/users/me", 200, "{\"username\":\"" + USERNAME + "\"}");
    }

    @Test
    void signIn_changesTheSessionId_andClosesTheOtherPages() throws Exception {
        StubBackend.stub("HEAD", AUTH, 200, null);
        final var browser = new Browser(this.root);
        final var loginPage = browser.openLogin();
        final var otherPage = browser.openLogin();
        final var holderOfTheOldId = new Browser(browser);

        final var click = loginPage.signIn("right");

        assertThat(browser.hasSameSessionAs(holderOfTheOldId)).as("session ID kept by the click").isFalse();
        assertThat(sessionCookieAttributes(click)).containsExactly("path=/", "HttpOnly", "SameSite=Lax", "Secure");
        assertThat(click.body()).as("browser told to poll, not to use push").contains("\"pollInterval\"",
                "\"DISABLED\"");

        assertThat(loginPage.awaitResult()).as("result of the check").contains("\"./\"", "\"_self\"");
        assertThat(browser.isSignedIn()).as("new ID signed in").isTrue();
        assertThat(holderOfTheOldId.isSignedIn()).as("old ID signed in").isFalse();
        assertThat(otherPage.isGone()).as("other page closed").isTrue();
    }

    @Test
    void failedSignIn_changesTheSessionId_andLeavesThePageUsable() throws Exception {
        StubBackend.stub("HEAD", AUTH, 401, null);
        final var browser = new Browser(this.root);
        final var loginPage = browser.openLogin();
        final var holderOfTheOldId = new Browser(browser);

        loginPage.signIn("wrong");

        assertThat(browser.hasSameSessionAs(holderOfTheOldId)).as("session ID kept by the click").isFalse();
        assertThat(loginPage.awaitResult()).contains("Invalid username or password");
        assertThat(browser.isSignedIn()).as("new ID signed in").isFalse();
        assertThat(holderOfTheOldId.isSignedIn()).as("old ID signed in").isFalse();

        StubBackend.stub("HEAD", AUTH, 200, null);
        loginPage.signIn("right");
        loginPage.awaitResult();
        assertThat(browser.isSignedIn()).as("signed in by the second attempt").isTrue();
    }

    /**
     * A request that waits for the session lock while the user clicks holds the old servlet session, not its ID. Vaadin
     * refuses it only if that session has ended; under a session that merely changed its ID, it would get a page.
     */
    @Test
    void signIn_endsTheServletSession_forRequestsAlreadyWaiting() throws Exception {
        StubBackend.stub("HEAD", AUTH, 200, null);
        final var browser = new Browser(this.root);
        final var loginPage = browser.openLogin();
        final var servletSession = this.latestSession.get();

        loginPage.signIn("right");

        assertThatIllegalStateException().isThrownBy(() -> servletSession.getAttribute("any"));
        loginPage.awaitResult();
        assertThat(browser.isSignedIn()).as("signed in").isTrue();
    }

    /** The other login page is opened while the check runs: the click closes any page opened before it. */
    @Test
    void wrongPassword_inLeftoverLoginPage_leavesTheUserSignedIn() throws Exception {
        StubBackend.stub("HEAD", AUTH, 200, null, SLOW);
        final var browser = new Browser(this.root);
        final var loginPage = browser.openLogin();
        loginPage.signIn("right");
        final var leftover = browser.openLogin();
        loginPage.awaitResult();
        assertThat(browser.isSignedIn()).as("signed in").isTrue();

        this.resetBackend();
        StubBackend.stub("HEAD", AUTH, 401, null);
        final var click = leftover.signIn("wrong");

        assertThat(click.body()).contains("\"./\"", "\"_self\"");
        assertThat(sessionCookies(click).isEmpty()).as("session ID kept by the click").isTrue();
        assertThat(StubBackend.requests()).extracting(StubBackend.Recorded::path)
                .noneMatch(path -> path.endsWith(AUTH));
        assertThat(browser.isSignedIn()).as("still signed in").isTrue();
    }

    @Test
    void overtakenCheck_signsNobodyIn() throws Exception {
        StubBackend.stub("HEAD", AUTH, 200, null, SLOW);
        final var browser = new Browser(this.root);
        browser.openLogin().signIn("right");
        while (StubBackend.requests().isEmpty()) {
            Thread.sleep(50);
        }
        final var overtakenCheckIsDone = System.nanoTime() + SLOW.plusSeconds(1).toNanos();

        StubBackend.stub("HEAD", AUTH, 401, null);
        final var laterPage = browser.openLogin();
        laterPage.signIn("wrong");
        assertThat(laterPage.awaitResult()).contains("Invalid username or password");

        Thread.sleep(Duration.ofNanos(Math.max(0, overtakenCheckIsDone - System.nanoTime())));
        assertThat(browser.isSignedIn()).as("signed in by the overtaken check").isFalse();
    }

    /** No view catches the failed request of a lazy grid, which Vaadin sends while it writes the response. */
    @Test
    void sessionExpiredInLazyGrid_opensTheLoginPageWithItsMessage() throws Exception {
        StubBackend.stub("HEAD", AUTH, 200, null);
        final var browser = new Browser(this.root);
        final var loginPage = browser.openLogin();
        loginPage.signIn("right");
        loginPage.awaitResult();
        StubBackend.stub("GET", "/posts/published", 401, null);

        final var posts = new Page(browser, "posts");

        assertThat(posts.content).contains("login?expired", "Session expired. Please log in again.");
        assertThat(browser.isSignedIn()).as("still signed in").isFalse();
    }

    @Test
    void passwordChange_movesTheUserToNewSession_andClosesTheOtherPages() throws Exception {
        final var browser = new Browser(this.root);
        final var page = openOwnUserPage(browser);
        StubBackend.stub("POST", PASSWORD_CHANGE, 200, null);
        final var otherPage = browser.openLogin();
        final var holderOfTheOldId = new Browser(browser);

        final var answer = page.changePassword("right", NEW_PASSWORD);

        assertThat(browser.hasSameSessionAs(holderOfTheOldId)).as("session ID kept by the change").isFalse();
        assertThat(holderOfTheOldId.isSignedIn()).as("old ID signed in").isFalse();
        assertThat(answer).contains(CHANGED);
        assertThat(otherPage.isGone()).as("other page closed").isTrue();
        assertThat(StubBackend.requests()).filteredOn(request -> request.path().endsWith(PASSWORD_CHANGE))
                .extracting(StubBackend.Recorded::authorization).containsExactly(credentials("right"));
        assertThat(browser.isSignedIn()).as("new ID signed in").isTrue();
        assertThat(StubBackend.requests().getLast()).extracting(StubBackend.Recorded::authorization)
                .isEqualTo(credentials(NEW_PASSWORD));
    }

    @Test
    void refusedPasswordChange_keepsTheSession_andTheDialog() throws Exception {
        final var browser = new Browser(this.root);
        final var page = openOwnUserPage(browser);
        StubBackend.stub("POST", PASSWORD_CHANGE, 422, "{\"message\":\"Current password is incorrect\"}");
        final var before = new Browser(browser);

        final var answer = page.changePassword("wrong", NEW_PASSWORD);

        assertThat(answer).contains("Failed to change password: Current password is incorrect").doesNotContain(CHANGED);
        assertThat(browser.hasSameSessionAs(before)).as("session ID kept").isTrue();
        assertThat(browser.isSignedIn()).as("still signed in").isTrue();
        StubBackend.stub("POST", PASSWORD_CHANGE, 200, null);
        assertThat(page.click("Change Password")).as("answer of the dialog, still open").contains(CHANGED);
    }

    /** Signs in and opens the user's own detail page, which offers to change the password. */
    private static Page openOwnUserPage(final Browser browser) throws IOException, InterruptedException {
        StubBackend.stub("HEAD", AUTH, 200, null);
        StubBackend.stub("GET", "/users/username/" + USERNAME, 200,
                "{\"publicId\":\"1\",\"username\":\"" + USERNAME + "\"}");
        StubBackend.stub("GET", "/user-groups/user/1", 200, "[]");
        final var loginPage = browser.openLogin();
        loginPage.signIn("right");
        loginPage.awaitResult();

        final var page = new Page(browser, "users/" + USERNAME);
        page.awaitText("Change Password");
        return page;
    }

    private static String credentials(final String password) {
        return "Basic "
                + Base64.getEncoder().encodeToString((USERNAME + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> sessionCookies(final HttpResponse<String> response) {
        return response.headers().allValues("Set-Cookie").stream().filter(value -> value.startsWith("JSESSIONID="))
                .toList();
    }

    /** Returns the attributes of the one session cookie a response sets, without the cookie's value. */
    private static List<String> sessionCookieAttributes(final HttpResponse<String> response) {
        final var cookies = sessionCookies(response);
        assertThat(cookies.size()).as("session cookies set").isEqualTo(1);
        return Arrays.stream(cookies.get(0).split(";", -1)).skip(1).map(String::strip).toList();
    }

    /** Knows the servlet session of the Vaadin session created last. */
    @ApplicationScoped
    static class LatestSession {

        @Nullable
        private volatile WrappedSession servletSession;

        void listen(@Observes final ServiceInitEvent event) {
            event.getSource().addSessionInitListener(init -> this.servletSession = init.getSession().getSession());
        }

        WrappedSession get() {
            return Objects.requireNonNull(this.servletSession);
        }
    }

    /** Keeps the session cookie the server set last, as a browser behind a TLS proxy does. */
    private static final class Browser {

        private final URI root;
        private String sessionCookie;

        Browser(final URI root) {
            this.root = root;
            this.sessionCookie = "";
        }

        /** Creates a second browser that has got hold of the session cookie {@code victim} has now. */
        Browser(final Browser victim) {
            this.root = victim.root;
            this.sessionCookie = victim.sessionCookie;
        }

        boolean hasSameSessionAs(final Browser other) {
            return this.sessionCookie.equals(other.sessionCookie);
        }

        Page openLogin() throws IOException, InterruptedException {
            return new Page(this, "login");
        }

        /** Tells which page {@code /login} leads to in a new tab: a signed-in user gets the start page. */
        boolean isSignedIn() throws IOException, InterruptedException {
            final var page = this.openLogin().content;
            final var startPage = page.contains(WELCOME);
            assertThat(page.contains("vaadin-password-field")).as("login page shown").isNotEqualTo(startPage);
            return startPage;
        }

        HttpResponse<String> send(final String query, @Nullable final String body)
                throws IOException, InterruptedException {
            final var request = HttpRequest.newBuilder(this.root.resolve("/?" + query)).timeout(Duration.ofSeconds(30))
                    .header("X-Forwarded-Proto", "https");
            if (!this.sessionCookie.isEmpty()) {
                request.header("Cookie", this.sessionCookie);
            }
            if (body != null) {
                request.header("Content-Type", "application/json; charset=UTF-8").POST(BodyPublishers.ofString(body));
            }
            final var response = HTTP.send(request.build(), BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            sessionCookies(response).forEach(cookie -> this.sessionCookie = cookie.split(";", 2)[0]);
            return response;
        }
    }

    /** A browser page, reduced to the part of Vaadin's UIDL protocol these tests take. */
    private static final class Page {

        private static final int ROOT_NODE = 1;

        private final Browser browser;
        private final int uiId;
        private final String csrfToken;
        private final ArrayNode changes = JSON.createArrayNode();
        private final String content;
        private int syncId;
        private int clientId;

        Page(final Browser browser, final String location) throws IOException, InterruptedException {
            this.browser = browser;
            final var config =
                    JSON.readTree(browser.send("v-r=init&location=" + location, null).body()).path("appConfig");
            this.uiId = config.path("v-uiId").intValue();
            this.csrfToken = config.path("uidl").path("Vaadin-Security-Key").textValue();

            // The init response holds an empty page. The client then asks for the view of its location.
            final var navigation = event(ROOT_NODE, "ui-navigate");
            navigation.putObject("data").put("route", location).put("query", "").put("appShellTitle", "")
                    .put("trigger", "").putNull("historyState");
            this.content = this.send(navigation).body();
        }

        /** Types into both fields and clicks Login; returns the response to that request, not the check's result. */
        HttpResponse<String> signIn(final String password) throws IOException, InterruptedException {
            return this.send(typing(this.nodeWith("label", "Username"), USERNAME),
                    typing(this.nodeWith("label", "Password"), password),
                    event(this.parentOf(this.nodeWith("text", "Login")), "click"));
        }

        /** Clicks the button with this text, the one added last; returns the response. */
        String click(final String text) throws IOException, InterruptedException {
            return this.send(event(this.parentOf(this.nodeWith("text", text)), "click")).body();
        }

        /** Opens the dialog, fills it in and submits it; returns the response to that click. */
        String changePassword(final String current, final String changed) throws IOException, InterruptedException {
            this.click("Change Password");
            this.send(typing(this.nodeWith("label", "Current Password"), current),
                    typing(this.nodeWith("label", "New Password"), changed),
                    typing(this.nodeWith("label", "Confirm New Password"), changed));
            return this.click("Change Password");
        }

        /** Sends empty requests until the page has this text, as data loaded in the background arrives. */
        void awaitText(final String text) throws IOException, InterruptedException {
            while (StreamSupport.stream(this.changes.spliterator(), false)
                    .noneMatch(change -> text.equals(change.path("value").asText()))) {
                Thread.sleep(50);
                this.send();
            }
        }

        /** Sends empty requests until one brings changes, which are those the finished check made to the page. */
        String awaitResult() throws IOException, InterruptedException {
            while (true) {
                final var body = this.send().body();
                if (JSON.readTree(body).has("changes")) {
                    return body;
                }
                Thread.sleep(50);
            }
        }

        /** Tells whether the server refuses this page's requests, as it does once it has closed the page. */
        boolean isGone() throws IOException, InterruptedException {
            return JSON.readTree(this.send().body()).path("meta").path("sessionExpired").booleanValue();
        }

        private HttpResponse<String> send(final JsonNode... invocations) throws IOException, InterruptedException {
            final var message = JSON.createObjectNode().put("csrfToken", this.csrfToken).put("syncId", this.syncId)
                    .put("clientId", this.clientId);
            message.putArray("rpc").addAll(List.of(invocations));
            final var response = this.browser.send("v-r=uidl&v-uiId=" + this.uiId, message.toString());
            final var answer = JSON.readTree(response.body());
            this.syncId = answer.path("syncId").intValue();
            this.clientId = answer.path("clientId").intValue();
            answer.path("changes").forEach(this.changes::add);
            return response;
        }

        private static ObjectNode event(final int node, final String type) {
            return JSON.createObjectNode().put("type", "event").put("node", node).put("event", type);
        }

        /** The message that sets a field's {@code value} property (feature 1) to what the user typed. */
        private static ObjectNode typing(final int node, final String value) {
            return JSON.createObjectNode().put("type", "mSync").put("node", node).put("feature", 1)
                    .put("property", "value").put("value", value);
        }

        private int nodeWith(final String key, final String value) {
            return this.node(
                    change -> key.equals(change.path("key").asText()) && value.equals(change.path("value").asText()),
                    key + " " + value);
        }

        private int parentOf(final int child) {
            return this.node(change -> StreamSupport.stream(change.path("addNodes").spliterator(), false)
                    .anyMatch(added -> added.intValue() == child), "child " + child);
        }

        private int node(final Predicate<JsonNode> matching, final String what) {
            return StreamSupport.stream(this.changes.spliterator(), false).filter(matching)
                    .reduce((older, newer) -> newer)
                    .orElseThrow(() -> new AssertionError("The page has no node with " + what)).path("node").intValue();
        }
    }
}
