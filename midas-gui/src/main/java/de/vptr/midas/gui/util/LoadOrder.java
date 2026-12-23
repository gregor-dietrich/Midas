package de.vptr.midas.gui.util;

import java.io.Serializable;

/**
 * Orders the overlapping loads of one list or chart, so that one which finishes late does not replace the result of a
 * newer one. A load that failed does not count as shown. An item and what is loaded for it may share an order only if
 * the second load starts once the item is shown. Not thread-safe: use it on the UI thread only.
 */
public final class LoadOrder implements Serializable {

    private int started;
    private int shown;

    /** Numbers a new load. */
    public int start() {
        return ++this.started;
    }

    /** Returns whether this load or a newer one has been shown, or all up to this one were marked as overtaken. */
    public boolean isOvertaken(final int load) {
        return load <= this.shown;
    }

    /** Marks the load as shown and returns {@code true}, unless it is overtaken. */
    public boolean show(final int load) {
        if (this.isOvertaken(load)) {
            return false;
        }
        this.shown = load;
        return true;
    }

    /** Marks every load started so far as overtaken, for content that is replaced at once. */
    public void overtakeAll() {
        this.shown = this.started;
    }
}
