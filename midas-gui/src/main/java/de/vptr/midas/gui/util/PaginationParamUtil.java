package de.vptr.midas.gui.util;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

import jakarta.annotation.Nullable;

/** Shared pagination helpers for GUI REST clients: parameter normalization and loading a complete list. */
public final class PaginationParamUtil {
    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 20;
    public static final int DEFAULT_RECENT_LIMIT = 10;
    public static final int MAX_SIZE = 100;

    private PaginationParamUtil() {
    }

    /** Normalizes page index to a non-negative value. */
    public static Integer sanitizePage(@Nullable final Integer page) {
        if (page == null) {
            return DEFAULT_PAGE;
        }
        return Math.max(DEFAULT_PAGE, page);
    }

    /** Normalizes page size to defaults and enforced max. */
    public static Integer sanitizeSize(@Nullable final Integer size) {
        if (size == null || size <= 0) {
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

    /**
     * Loads a complete list, requesting pages of {@link #MAX_SIZE} items until one comes back with fewer. A page that
     * fails fails the whole call, so a partial list is never returned.
     *
     * <p>
     * The endpoint must honour {@code page}, or the loop may not end, and must not cap {@code size} below
     * {@link #MAX_SIZE}, or the first page already looks like the last. It must also sort by a unique key, or its pages
     * may overlap or leave items out. Each page is a query of its own, so a change between two requests can still show.
     * An item that joins the part already read moves the rest back by one, and the last item read comes again; an item
     * that leaves that part moves the rest forward, and one item is missing.
     *
     * @param fetchPage
     *            requests one page, given its index and size
     * @return the items of all pages, in the order received
     */
    public static <T> List<T> fetchAllPages(final BiFunction<Integer, Integer, List<T>> fetchPage) {
        final List<T> items = new ArrayList<>();
        int page = DEFAULT_PAGE;
        List<T> fetched;
        do {
            fetched = fetchPage.apply(page, MAX_SIZE);
            items.addAll(fetched);
            page++;
        } while (fetched.size() >= MAX_SIZE);
        return items;
    }
}
