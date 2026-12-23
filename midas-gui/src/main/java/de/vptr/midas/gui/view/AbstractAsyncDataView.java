package de.vptr.midas.gui.view;

import java.util.function.Consumer;
import java.util.function.Supplier;

import jakarta.annotation.Nullable;

import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;

import de.vptr.midas.gui.util.MidasErrorHandler;
import de.vptr.midas.gui.util.UiAsyncExecutor;

/** View for base async data. */
public abstract class AbstractAsyncDataView extends VerticalLayout {

    /**
     * Runs dataLoader off the UI thread, then dispatches result to onSuccess on the UI thread. Errors are handled
     * centrally via MidasErrorHandler.
     */
    protected <T> void loadDataAsync(final Supplier<T> dataLoader, final Consumer<T> onSuccess) {
        this.loadDataAsync(dataLoader, onSuccess, UiAsyncExecutor.DEFAULT_TIMEOUT_SECONDS);
    }

    /**
     * Runs dataLoader off the UI thread with a custom timeout.
     */
    protected <T> void loadDataAsync(final Supplier<T> dataLoader, final Consumer<T> onSuccess,
            final int timeoutSeconds) {
        UiAsyncExecutor.execute(dataLoader, onSuccess, MidasErrorHandler::handleInUiContext, timeoutSeconds);
    }

    /**
     * Runs dataLoader off the UI thread, dispatching result to onSuccess and errors to a custom onError handler — both
     * on the UI thread.
     */
    protected <T> void loadDataAsync(final Supplier<T> dataLoader, final Consumer<T> onSuccess,
            final Consumer<Throwable> onError) {
        this.loadDataAsync(dataLoader, onSuccess, onError, UiAsyncExecutor.DEFAULT_TIMEOUT_SECONDS);
    }

    /**
     * Full variant with custom error handler and timeout.
     */
    protected <T> void loadDataAsync(final Supplier<T> dataLoader, final Consumer<T> onSuccess,
            final Consumer<Throwable> onError, final int timeoutSeconds) {
        UiAsyncExecutor.execute(dataLoader, onSuccess, onError, timeoutSeconds);
    }

    /** Returns what a component runs when the session has expired: go to the login. */
    protected Runnable getAuthFailureRunnable() {
        return () -> this.getUI().ifPresent(ui -> ui.navigate(LoginView.class));
    }

    /** Creates a styled clickable span for grid cells. */
    protected Span createClickableSpan(@Nullable final String text, final Consumer<Span> clickHandler) {
        final var span = new Span(text != null ? text : "");
        span.getStyle().set("color", "var(--lumo-primary-text-color)");
        span.getStyle().set("cursor", "pointer");
        span.getStyle().set("width", "100%");
        span.getStyle().set("display", "block");
        span.addClickListener(ignore -> clickHandler.accept(span));
        return span;
    }
}
