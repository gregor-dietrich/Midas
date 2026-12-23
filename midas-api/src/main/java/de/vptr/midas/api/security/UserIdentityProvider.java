package de.vptr.midas.api.security;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Objects;

import jakarta.annotation.Nullable;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import jakarta.transaction.Transactional;

import org.eclipse.microprofile.context.ManagedExecutor;
import org.jboss.logging.Logger;

import de.vptr.midas.api.entity.UserEntity;
import de.vptr.midas.api.util.LogSanitizer;
import de.vptr.midas.api.util.UsernameUtil;
import io.quarkus.elytron.security.common.BcryptUtil;
import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.IdentityProvider;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.UsernamePasswordAuthenticationRequest;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;
import io.vertx.core.Vertx;

/** Type definition. */
@ApplicationScoped
public class UserIdentityProvider implements IdentityProvider<UsernamePasswordAuthenticationRequest> {

    private static final Logger LOG = Logger.getLogger(UserIdentityProvider.class);

    /**
     * A real, valid bcrypt hash used as a constant-time decoy when the user does not exist or is disabled. It is
     * computed once at class load so that {@link PasswordHashingService#verifyPassword} actually runs the bcrypt KDF on
     * the decoy path, equalising response time with the genuine wrong-password path and preventing timing-based
     * username enumeration. (A malformed hash would make verifyPassword fail fast and defeat the protection.)
     */
    private static final String DUMMY_HASH = BcryptUtil.bcryptHash("midas-timing-protection-decoy");

    @Inject
    ManagedExecutor executor;

    @Inject
    EntityManager entityManager;

    @Inject
    PasswordHashingService passwordHashingService;

    @Inject
    AuthFailureRateLimitService authFailureRateLimitService;

    @Inject
    LoginAttemptService loginAttemptService;

    @Override
    public Class<UsernamePasswordAuthenticationRequest> getRequestType() {
        return UsernamePasswordAuthenticationRequest.class;
    }

    @Override
    public Uni<SecurityIdentity> authenticate(final UsernamePasswordAuthenticationRequest request,
            final AuthenticationRequestContext context) {

        final var username = request.getUsername();
        final var password = request.getPassword() != null ? request.getPassword().getPassword().clone() : null;

        // AuthFailureRateLimitFilter stores it for every request, before authentication
        final var vertxContext = Vertx.currentContext();
        final String ip = vertxContext != null ? vertxContext.getLocal("midas.client-ip") : null;

        return Uni.createFrom()
                .item(() -> this.authenticateUser(username, password, Objects.requireNonNullElse(ip, "unknown")))
                .runSubscriptionOn(this.executor);
    }

    SecurityIdentity authenticateUser(@Nullable final String givenUsername, @Nullable final char[] password,
            final String ip) {
        // The lookup, the principal and both throttles use the stored spelling; an absent name matches no user
        final var username = Objects.requireNonNullElse(UsernameUtil.normalize(givenUsername), "");
        final var clientKey = username + ":" + ip;
        try {
            if (this.authFailureRateLimitService.isBlocked(clientKey)) {
                throw new AuthenticationFailedException("Too many invalid authentication attempts");
            }

            final var delay = this.loginAttemptService.getDelay(username, ip);
            if (delay > 0) {
                try {
                    // Sleep before opening a DB transaction to avoid holding a pooled connection
                    Thread.sleep(Math.min(delay * 1000, 30_000));
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            return this.performAuthentication(username, password, ip, clientKey);
        } finally {
            clearPassword(password);
        }
    }

    @Transactional
    SecurityIdentity performAuthentication(final String username, @Nullable final char[] password, final String ip,
            final String clientKey) {
        final var user = findUser(username);

        if (!isAuthenticable(user)) {
            throw this.rejectInvalidUser(user, username, ip, clientKey);
        }

        final String passwordStr = password != null ? new String(password) : "";
        final String storedHash = user != null && user.password != null ? user.password : "";

        if (!this.passwordHashingService.verifyPassword(passwordStr, storedHash)) {
            this.recordAuthFailure(username, ip, clientKey);
            throw new AuthenticationFailedException("Invalid credentials");
        }

        this.loginAttemptService.recordSuccess(username, ip);
        if (user != null) {
            this.updateLastLogin(user.id);
        }

        return QuarkusSecurityIdentity.builder().setPrincipal(new QuarkusPrincipal(username)).build();
    }

    @Nullable
    private static UserEntity findUser(final String username) {
        // PostgreSQL refuses a NUL character, so such a name matches no user
        return username.indexOf('\0') >= 0 ? null : UserEntity.find("username = ?1", username).firstResult();
    }

    private static boolean isAuthenticable(@Nullable final UserEntity user) {
        return user != null && !user.banned && user.activated && user.password != null;
    }

    private AuthenticationFailedException rejectInvalidUser(@Nullable final UserEntity user, final String username,
            final String ip, final String clientKey) {
        // Run a real bcrypt verification against a decoy hash to prevent timing-based username enumeration
        this.passwordHashingService.verifyPassword("dummy", DUMMY_HASH);
        this.recordAuthFailure(username, ip, clientKey);

        if (user == null || user.password == null) {
            return new AuthenticationFailedException("Invalid credentials");
        }
        if (user.banned) {
            return new AuthenticationFailedException("User is banned");
        }
        return new AuthenticationFailedException("User is not activated");
    }

    private void recordAuthFailure(final String username, final String ip, final String clientKey) {
        this.authFailureRateLimitService.recordFailure(clientKey);
        this.loginAttemptService.recordFailure(username, ip);
    }

    private void updateLastLogin(@Nullable final Long userId) {
        // Update lastLogin - ignore optimistic lock exceptions as they're not critical
        // for authentication
        try {
            this.entityManager.createQuery("UPDATE UserEntity u SET u.lastLogin = :now WHERE u.id = :id")
                    .setParameter("now", LocalDateTime.now(ZoneOffset.UTC)).setParameter("id", userId).executeUpdate();
        } catch (final OptimisticLockException e) {
            LOG.debugf("Failed to update last_login for user %s (concurrent login): %s", LogSanitizer.sanitize(userId),
                    LogSanitizer.sanitize(e.getMessage()));
        }
    }

    private static void clearPassword(@Nullable final char[] password) {
        if (password == null) {
            return;
        }
        Arrays.fill(password, '\0');
    }
}
