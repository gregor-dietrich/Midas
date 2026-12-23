package de.vptr.midas.gui.service;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import jakarta.annotation.Nullable;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.VaadinResponse;
import com.vaadin.flow.server.VaadinService;
import com.vaadin.flow.server.VaadinServletRequest;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.server.VaadinSessionState;
import com.vaadin.flow.shared.communication.PushMode;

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
    /** The ticket the last {@link #renewSession()} issued, until a credential check has signed in with it. */
    private static final SessionAttribute<String> TICKET_ATTRIBUTE =
            SessionAttribute.of("sign-in.ticket", String.class);

    @Inject
    @RestClient
    AuthClient authClient;

    @Inject
    UserRankService userRankService;

    @Inject
    SessionAuthorizationStore sessionAuthorizationStore;

    /**
     * Prepares the session for a sign-in: moves it to a new servlet session with a new ID, closes every page of the
     * session but the current one, and issues the ticket the credential check needs to sign in.
     *
     * <p>
     * The old servlet session ends here. {@code changeSessionId()}, which Vaadin recommends instead, would only rename
     * it: a request that found it under the old ID and still waits for the session lock would go on, and could open a
     * page that is signed in as soon as the user is. The user's own waiting requests are refused as well, which makes
     * the browser load the page anew.
     *
     * <p>
     * Call it in the request of the click, before the check starts. A background thread, a {@code ui.access} task or a
     * message over a WebSocket has no response, so the browser would never get the cookie with the new ID.
     *
     * <p>
     * The current page has push switched off from here on, so it has to poll for the result. The server does not notice
     * when a push connection opened under the ended servlet session drops: it would go on pushing, and once the browser
     * reconnects, sending what it missed would block a server thread, and every new push connection, for a minute. Do
     * not switch push on again: a browser that is just reconnecting then loses the result.
     *
     * <p>
     * A closed page leaves the session, and loses its push connection, at the end of this request. Its browser then
     * reconnects, learns that the page is gone and loads it anew.
     *
     * @return the ticket to pass to {@link #authenticate}; it works once, and only until this method is called again
     * @throws IllegalStateException
     *             if there is no current request, response, session or page, or the session has already ended
     */
    public String renewSession() {
        final var ticket = UUID.randomUUID().toString();
        this.renewServletSession(session -> TICKET_ATTRIBUTE.write(session, ticket));
        return ticket;
    }

    /**
     * Does what {@link #renewSession()} describes, apart from the ticket. {@code whileLocked} changes the session once
     * it has moved, under the same lock and before the other pages are closed.
     */
    @SuppressWarnings("removal")
    private void renewServletSession(final Consumer<VaadinSession> whileLocked) {
        final var request = VaadinServletRequest.getCurrent();
        final var session = VaadinSession.getCurrent();
        final var currentUi = UI.getCurrent();
        if (request == null || VaadinResponse.getCurrent() == null || session == null || currentUi == null) {
            throw new IllegalStateException("Renewing the session needs a current request, response, session and page");
        }

        withSessionLock(session, () -> {
            if (session.getState() != VaadinSessionState.OPEN) {
                throw new IllegalStateException("The session has already ended");
            }
            currentUi.getPushConfiguration().setPushMode(PushMode.DISABLED);
            VaadinService.reinitializeSession(request);
            whileLocked.accept(session);

            List.copyOf(session.getUIs()).stream().filter(ui -> !ui.equals(currentUi))
                    .forEach(ui -> ui.accessSynchronously(ui::close));
        });
    }

    /**
     * Checks the user's credentials and signs the session in, provided it has not ended and {@code ticket} is the one
     * {@link #renewSession()} issued last. A later click on Login therefore defeats a check that is still running. Such
     * a check reports invalid credentials, which nobody sees: its page is closed, or has already shown a timeout.
     *
     * <p>
     * Any failed check leaves the session as it is.
     *
     * <p>
     * Note: Do NOT add @Timeout here. The UiAsyncExecutor applies timeout at the call site. Timeout interceptors fail
     * on non-Quarkus threads that lack config context.
     */
    public AuthResultDto authenticate(final String username, final String password, final String ticket) {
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
            final var authHeader = basicAuthHeader(username, password);

            this.authClient.validateCredentials(authHeader);

            final var session = VaadinSession.getCurrent();
            if (session == null) {
                LOG.warn("No VaadinSession available after successful credential validation");
                return AuthResultDto.backendUnavailable();
            }

            if (!this.establishSession(session, username, authHeader, ticket)) {
                LOG.debug("Ignoring a credential check whose ticket or session is no longer valid");
                return AuthResultDto.invalidCredentials();
            }

            LOG.trace("User authenticated successfully");
            return AuthResultDto.success();

        } catch (final WebApplicationException e) {
            return failedCheck(e.getResponse().getStatus());
        } catch (final ProcessingException e) {
            LOG.error("Backend connection failed during authentication", e);
            return AuthResultDto.backendUnavailable();
        } catch (final RuntimeException e) {
            LOG.error("Unexpected error during authentication", e);
            return AuthResultDto.backendUnavailable();
        }
    }

    private static AuthResultDto failedCheck(final int status) {
        if (status == 401) {
            LOG.trace("Authentication failed - invalid credentials");
            return AuthResultDto.invalidCredentials();
        }
        LOG.errorf("Backend returned HTTP error %s during authentication", status);
        return AuthResultDto.backendUnavailable();
    }

    private static String basicAuthHeader(final String username, final String password) {
        return "Basic "
                + Base64.getEncoder().encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    private static boolean isBlank(@Nullable final String value) {
        return value == null || value.trim().isEmpty();
    }

    /** Signs an open session in and uses up the ticket; otherwise, or if the ticket is not valid, returns false. */
    private boolean establishSession(final VaadinSession session, final String username, final String authHeader,
            final String ticket) {
        return withSessionLock(session, () -> {
            if (session.getState() != VaadinSessionState.OPEN
                    || TICKET_ATTRIBUTE.read(session, LOG).filter(stored -> stored.equals(ticket)).isEmpty()) {
                return false;
            }

            final var sessionId = this.sessionAuthorizationStore.createSession(authHeader);

            // The API stores usernames in lower case and signs in any spelling; the views compare with the stored one
            USERNAME_ATTRIBUTE.write(session, username.toLowerCase(Locale.ROOT));
            SESSION_ID_ATTRIBUTE.write(session, sessionId);
            AUTHENTICATED_ATTRIBUTE.write(session, Boolean.TRUE);
            TICKET_ATTRIBUTE.clear(session);
            return true;
        });
    }

    /**
     * Keeps the session signed in after its user has changed the password: the stored header holds the old one. The
     * session moves on as {@link #renewSession()} describes, so that a copy of its cookie no longer signs anyone in.
     * Call it in the request of the click, and load the current page anew afterwards, as its push is switched off. Does
     * nothing if the session is not signed in.
     *
     * @throws IllegalStateException
     *             under the conditions of {@link #renewSession()}, if the session is signed in
     */
    public void replacePassword(final String newPassword) {
        final var session = VaadinSession.getCurrent();
        if (session == null) {
            return;
        }
        withSessionLock(session,
                () -> USERNAME_ATTRIBUTE.read(session, LOG)
                        .ifPresent(username -> SESSION_ID_ATTRIBUTE.read(session, LOG).ifPresent(
                                sessionId -> this.renewServletSession(ignore -> this.sessionAuthorizationStore
                                        .replaceAuthorization(sessionId, basicAuthHeader(username, newPassword))))));
    }

    /** Logs out the current user. */
    public void logout() {
        LOG.trace("Logging out current user");

        final var session = VaadinSession.getCurrent();
        if (session != null) {
            withSessionLock(session, () -> {
                this.userRankService.clearCachedUserRank();
                final var sessionId = SESSION_ID_ATTRIBUTE.read(session, LOG).orElse(null);
                if (sessionId != null) {
                    this.sessionAuthorizationStore.revokeSession(sessionId);
                }
                this.clearAuthenticationState(session);
                session.close();
            });
        }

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
