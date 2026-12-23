package de.vptr.midas.api.security;

import java.nio.charset.StandardCharsets;

import jakarta.annotation.Nullable;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.validation.ValidationException;

import io.quarkus.elytron.security.common.BcryptUtil;

/**
 * Service for hashing and verifying passwords using Bcrypt.
 */
@ApplicationScoped
public class PasswordHashingService {

    /**
     * Hashes a password using Bcrypt.
     *
     * @param password
     *            the plain text password
     * @return the hashed password
     */
    public String hashPassword(@Nullable final String password) {
        if (password == null) {
            throw new IllegalArgumentException("Password must not be null");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ValidationException("Password must not exceed 72 bytes when encoded as UTF-8");
        }
        return BcryptUtil.bcryptHash(password);
    }

    /**
     * Verifies a password against a stored Bcrypt hash.
     *
     * @param password
     *            the plain text password to verify
     * @param hash
     *            the stored password hash
     * @return true if the password matches, false otherwise
     */
    public boolean verifyPassword(@Nullable final String password, @Nullable final String hash) {
        // An empty password costs a bcrypt run too: a fast answer would tell an active account from an unknown one
        if (password == null || hash == null || hash.isEmpty()) {
            return false;
        }
        try {
            return BcryptUtil.matches(password, hash);
        } catch (final Exception e) {
            // Return false for invalid hash formats or other cryptographic errors
            return false;
        }
    }
}
