package de.vptr.midas.api.util;

import java.util.Locale;

import jakarta.annotation.Nullable;

/** The one spelling a username is stored, looked up and rate-limited under. */
public final class UsernameUtil {

    private UsernameUtil() {
    }

    /**
     * Returns the username in lower case, so that names differing only in case are the same user (#82). Every username
     * that comes from a client goes through here before it is stored, looked up or used as a throttle key.
     */
    @Nullable
    public static String normalize(@Nullable final String username) {
        return username != null ? username.toLowerCase(Locale.ROOT) : null;
    }
}
