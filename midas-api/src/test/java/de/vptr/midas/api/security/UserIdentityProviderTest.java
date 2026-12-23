package de.vptr.midas.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import de.vptr.midas.api.util.TestUtil;
import io.quarkus.security.identity.request.UsernamePasswordAuthenticationRequest;
import io.quarkus.test.junit.QuarkusTest;

// Literal client IPs are the subject under test here, not a hard-coded endpoint.
@SuppressWarnings("PMD.AvoidUsingHardCodedIP")
@QuarkusTest
class UserIdentityProviderTest {

    @Inject
    UserIdentityProvider userIdentityProvider;

    @Inject
    LoginAttemptService loginAttemptService;

    @Test
    void testGetRequestType() {
        assertEquals(UsernamePasswordAuthenticationRequest.class, this.userIdentityProvider.getRequestType());
    }

    @Test
    void testAuthenticateSuccess() {
        // given
        final var username = "admin";
        final var password = "admin";

        // when
        final var identity = this.userIdentityProvider.authenticateUser(username, password.toCharArray(), "unknown");

        // then
        assertFalse(identity.isAnonymous());
        assertEquals("admin", identity.getPrincipal().getName());
    }

    @Test
    void testAuthenticateUserNotFound() {
        // given
        final var username = "nonexistent";
        final var password = "password";

        // when / then
        final var exception = assertThrows(Exception.class,
                () -> this.userIdentityProvider.authenticateUser(username, password.toCharArray(), "unknown"));
        assertEquals("Invalid credentials", exception.getMessage());
    }

    /** PostgreSQL refuses a NUL character, so such a name must not reach the lookup (#193). */
    @Test
    void testAuthenticateUsernameWithNul() {
        // given
        final var username = "ad\0min";
        final var password = "admin";

        // when / then
        final var exception = assertThrows(Exception.class,
                () -> this.userIdentityProvider.authenticateUser(username, password.toCharArray(), "unknown"));
        assertEquals("Invalid credentials", exception.getMessage());
    }

    @Test
    void testBasicAuthWithNulInUsernameIsUnauthorized() {
        TestUtil.given().header("X-Forwarded-For", "198.51.100.32").auth().preemptive().basic("ad\0min", "admin").when()
                .get("/api/v1/users/me").then().statusCode(401);
    }

    @Test
    void testAuthenticateInvalidPassword() {
        // given
        final var username = "admin";
        final var password = "wrongpassword";

        // when / then
        final var exception = assertThrows(Exception.class,
                () -> this.userIdentityProvider.authenticateUser(username, password.toCharArray(), "unknown"));
        assertEquals("Invalid credentials", exception.getMessage());
    }

    @Test
    void testAuthenticateBannedUser() {
        // given
        final var username = "banneduser";
        final var password = "bannedUser";

        // when / then
        final var exception = assertThrows(Exception.class,
                () -> this.userIdentityProvider.authenticateUser(username, password.toCharArray(), "unknown"));
        assertEquals("User is banned", exception.getMessage());
    }

    @Test
    void testAuthenticateNotActivatedUser() {
        // given
        final var username = "notactivateduser";
        final var password = "notActivatedUser";

        // when / then
        final var exception = assertThrows(Exception.class,
                () -> this.userIdentityProvider.authenticateUser(username, password.toCharArray(), "unknown"));
        assertEquals("User is not activated", exception.getMessage());
    }

    /** Sign-in ignores a username's case, so failures under any spelling add up to one delay (#82). */
    @Test
    void testFailuresUnderDifferentSpellingsShareOneDelay() {
        final String ip = "198.51.100.31";
        for (final String username : List.of("Delayed_User", "DELAYED_USER", "delayed_user", "dELAYED_user",
                "Delayed_USER")) {
            assertEquals(0, this.loginAttemptService.getDelay("delayed_user", ip));
            TestUtil.given().header("X-Forwarded-For", ip).auth().preemptive().basic(username, "invalid_password")
                    .when().get("/api/v1/users/me").then().statusCode(401);
        }
        assertEquals(1, this.loginAttemptService.getDelay("delayed_user", ip));
    }
}
