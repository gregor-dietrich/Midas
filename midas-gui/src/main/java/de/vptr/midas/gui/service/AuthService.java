package de.vptr.midas.gui.service;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.function.Supplier;

import jakarta.annotation.Nullable;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import com.vaadin.flow.server.VaadinServletRequest;
import com.vaadin.flow.server.VaadinSession;

import de.vptr.midas.gui.client.AuthClient;
import de.vptr.midas.gui.dto.AuthResultDto;
import de.vptr.midas.gui.exception.AuthenticationException;

/** Component. */
@ApplicationScoped
public class AuthService {
    private static final Logger LOG = Logger.getLogger(AuthService.class);
    private static final SessionAttribute<String> USERNAME_ATTRIBUTE =
            SessionAttribute.of("authenticated.username", String.class);
    private static final SessionAttribute<String> SESSION_ID_ATTRIBUTE =
            SessionAttribute.of("authenticated.session-id", String.class);
    private static final SessionAttribute<Boolean> AUTHENTICATED_ATTRIBUTE =
            SessionAttribute.of("authenticated.status", Boolean.class);

    @Inject
    @RestClient
    AuthClient authClient;

    @Inject
    UserRankService userRankService;

    @Inject
    SessionAuthorizationStore sessionAuthorizationStore;

    /**
     * Authenticates the user credentials.
     *
     * <p>
     * Note: Do NOT add @Timeout here. The UiAsyncExecutor applies timeout at the call site. Timeout interceptors fail
     * on non-Quarkus threads that lack config context.
     */
    public AuthResultDto authenticate(final String username, final String password) {
        LOG.trace("Starting authentication");

        if (isBlank(username) || isBlank(password)) {
            LOG.trace("Username or password is empty");
            return AuthResultDto.invalidInput();
        }
        // Basic Auth splits at the first colon, so the rest of the name would count as part of the password
        if (username.contains(":")) {
            return AuthResultDto.invalidCredentials();
        }

        try {
            final var authHeader = "Basic "
                    + Base64.getEncoder().encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));

            this.authClient.validateCredentials(authHeader);

            final var session = VaadinSession.getCurrent();
            if (session == null) {
                LOG.warn("No VaadinSession available after successful credential validation");
                return AuthResultDto.backendUnavailable();
            }

            this.establishSession(session, username, authHeader);

            LOG.trace("User authenticated successfully");
            return AuthResultDto.success();

        } catch (final WebApplicationException e) {
            if (e.getResponse().getStatus() == 401) {
                LOG.trace("Authentication failed - invalid credentials");
                return AuthResultDto.invalidCredentials();
            } else {
                LOG.errorf("Backend returned HTTP error %s during authentication", e.getResponse().getStatus());
                return AuthResultDto.backendUnavailable();
            }
        } catch (final ProcessingException e) {
            LOG.error("Backend connection failed during authentication", e);
            return AuthResultDto.backendUnavailable();
        } catch (final RuntimeException e) {
            LOG.error("Unexpected error during authentication", e);
            return AuthResultDto.backendUnavailable();
        }
    }

    private static boolean isBlank(@Nullable final String value) {
        return value == null || value.trim().isEmpty();
    }

    private void establishSession(final VaadinSession session, final String username, final String authHeader) {
        withSessionLock(session, () -> {
            final var previousSessionId = SESSION_ID_ATTRIBUTE.read(session, LOG).orElse(null);
            if (previousSessionId != null) {
                this.sessionAuthorizationStore.revokeSession(previousSessionId);
            }
            final var sessionId = this.sessionAuthorizationStore.createSession(authHeader);

            // The API stores usernames in lower case and signs in any spelling; the views compare with the stored one
            USERNAME_ATTRIBUTE.write(session, username.toLowerCase(Locale.ROOT));
            SESSION_ID_ATTRIBUTE.write(session, sessionId);
            AUTHENTICATED_ATTRIBUTE.write(session, Boolean.TRUE);
        });
    }

    /** Logs out the current user. */
    public void logout() {
        LOG.trace("Logging out current user");

        // Clear cached user rank before closing the session
        this.userRankService.clearCachedUserRank();

        final var session = VaadinSession.getCurrent();
        if (session != null) {
            withSessionLock(session, () -> {
                final var sessionId = SESSION_ID_ATTRIBUTE.read(session, LOG).orElse(null);
                if (sessionId != null) {
                    this.sessionAuthorizationStore.revokeSession(sessionId);
                }
                this.clearAuthenticationState(session);
                session.close();
            });
        }

        // Invalidate underlying HTTP session to prevent session fixation
        final var httpRequest = VaadinServletRequest.getCurrent();
        if (httpRequest != null) {
            final var httpSession = httpRequest.getSession(false);
            if (httpSession != null) {
                httpSession.invalidate();
            }
        }

        LOG.trace("User logged out");
    }

    /** Returns whether the authenticated. */
    public boolean isAuthenticated() {
        final var session = VaadinSession.getCurrent();
        if (session == null) {
            LOG.trace("No VaadinSession available, returning not authenticated");
            return false;
        }

        return withSessionLock(session, () -> {
            final var authenticated = AUTHENTICATED_ATTRIBUTE.read(session, LOG).orElse(Boolean.FALSE);
            if (!authenticated) {
                LOG.trace("Checking authentication status: false");
                return false;
            }
            final var sessionId = SESSION_ID_ATTRIBUTE.read(session, LOG).orElse(null);
            if (sessionId == null) {
                LOG.warn("Session marked authenticated but has no session id");
                this.clearAuthenticationState(session);
                return false;
            }
            final var hasAuthorization = this.sessionAuthorizationStore.resolveAuthorization(sessionId) != null;
            if (!hasAuthorization) {
                LOG.warn("Session marked authenticated but has no authorization mapping");
                this.clearAuthenticationState(session);
            }
            final var result = hasAuthorization;
            LOG.tracef("Checking authentication status: %s", result);
            return result;
        });
    }

    /** Returns the authorization header for the current authenticated session. */
    @Nullable
    public String getAuthorizationHeader() {
        if (!this.isAuthenticated()) {
            LOG.warn("Attempting to get auth header but user is not authenticated");
            return null;
        }

        final var session = VaadinSession.getCurrent();
        if (session == null) {
            LOG.warn("No VaadinSession available, cannot read authorization");
            return null;
        }

        return withSessionLock(session, () -> {
            final var sessionId = SESSION_ID_ATTRIBUTE.read(session, LOG).orElse(null);
            if (sessionId == null) {
                LOG.warn("No session id available for authenticated session");
                this.clearAuthenticationState(session);
                return null;
            }
            final var header = this.sessionAuthorizationStore.resolveAuthorization(sessionId);
            if (header == null) {
                LOG.warn("Authorization mapping missing for current session");
                this.clearAuthenticationState(session);
                return null;
            }

            return header;
        });
    }

    /**
     * Returns the authorization header or throws when the session is not authenticated.
     */
    public String requireAuthorizationHeader() {
        final var authHeader = this.getAuthorizationHeader();
        if (authHeader == null) {
            throw new AuthenticationException("Authentication required");
        }
        return authHeader;
    }

    /**
     * Returns the username of the currently authenticated user, or null if not authenticated.
     */
    @Nullable
    public String getUsername() {
        final var session = VaadinSession.getCurrent();
        if (session == null) {
            return null;
        }
        return withSessionLock(session, () -> USERNAME_ATTRIBUTE.read(session, LOG).orElse(null));
    }

    /** Returns whether the session belongs to the user with this username. */
    public boolean isCurrentUser(@Nullable final String username) {
        final var currentUsername = this.getUsername();
        return currentUsername != null && currentUsername.equals(username);
    }

    private void clearAuthenticationState(final VaadinSession session) {
        USERNAME_ATTRIBUTE.clear(session);
        SESSION_ID_ATTRIBUTE.clear(session);
        AUTHENTICATED_ATTRIBUTE.write(session, Boolean.FALSE);
    }

    private static void withSessionLock(final VaadinSession session, final Runnable action) {
        session.lock();
        try {
            action.run();
        } finally {
            session.unlock();
        }
    }

    private static <T> T withSessionLock(final VaadinSession session, final Supplier<T> supplier) {
        session.lock();
        try {
            return supplier.get();
        } finally {
            session.unlock();
        }
    }
}
