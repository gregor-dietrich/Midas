package de.vptr.midas.api.util;

import com.github.f4b6a3.ulid.UlidCreator;

/**
 * Utility class for generating ULIDs.
 */
public final class UlidUtil {

    private UlidUtil() {
        // Utility class
    }

    public static String generate() {
        return UlidCreator.getUlid().toString();
    }
}
