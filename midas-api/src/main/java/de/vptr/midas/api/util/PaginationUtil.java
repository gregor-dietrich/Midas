package de.vptr.midas.api.util;

/** Shared pagination normalization helpers for REST resources. */
public final class PaginationUtil {
    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 20;
    public static final int DEFAULT_RECENT_LIMIT = 10;
    public static final int MAX_SIZE = 100;
    /** The last page whose row offset still fits an int at {@link #MAX_SIZE}. */
    public static final int MAX_PAGE = Integer.MAX_VALUE / MAX_SIZE;

    private PaginationUtil() {
    }

    /** Normalizes page index to a non-negative value and enforced max. */
    public static int sanitizePage(final int page) {
        return Math.clamp(page, DEFAULT_PAGE, MAX_PAGE);
    }

    /** Normalizes page size to defaults and enforced max. */
    public static int sanitizeSize(final int size) {
        if (size <= 0) {
            return DEFAULT_SIZE;
        }
        return Math.min(size, MAX_SIZE);
    }

    /** Normalizes recent-item limit to defaults and enforced max. */
    public static int sanitizeRecentLimit(final int limit) {
        if (limit <= 0) {
            return DEFAULT_RECENT_LIMIT;
        }
        return Math.min(limit, MAX_SIZE);
    }
}
