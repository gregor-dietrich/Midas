package de.vptr.midas.gui.view;

import java.util.function.Consumer;
import java.util.function.Supplier;

import jakarta.annotation.Nullable;

import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;

import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.util.LoadOrder;
import de.vptr.midas.gui.util.MidasErrorHandler;
import de.vptr.midas.gui.util.UiAsyncExecutor;

/** View for base async data. */
public abstract class AbstractAsyncDataView extends VerticalLayout {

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

    /**
     * Like {@link #loadDataAsync}, for loads that can overlap: the result and the error of a load that a newer one of
     * the same order has overtaken are dropped, unless the error is an expired session.
     */
    protected <T> void loadLatestAsync(final LoadOrder order, final Supplier<T> dataLoader,
            final Consumer<T> onSuccess) {
        this.loadLatestAsync(order, dataLoader, onSuccess, MidasErrorHandler::handleInUiContext);
    }

    /** Variant with a custom error handler. */
    protected <T> void loadLatestAsync(final LoadOrder order, final Supplier<T> dataLoader, final Consumer<T> onSuccess,
            final Consumer<Throwable> onError) {
        this.loadLatestAsync(order, dataLoader, onSuccess, onError, UiAsyncExecutor.DEFAULT_TIMEOUT_SECONDS);
    }

    /** Variant with a custom error handler and timeout. */
    protected <T> void loadLatestAsync(final LoadOrder order, final Supplier<T> dataLoader, final Consumer<T> onSuccess,
            final Consumer<Throwable> onError, final int timeoutSeconds) {
        this.loadInOrder(order, dataLoader, onSuccess, onError, () -> {
        }, timeoutSeconds);
    }

    /** Variant for searches: onEnd runs when the load has ended, even if it is overtaken. */
    protected <T> void searchLatestAsync(final LoadOrder order, final Supplier<T> dataLoader,
            final Consumer<T> onSuccess, final Runnable onEnd) {
        this.loadInOrder(order, dataLoader, onSuccess, MidasErrorHandler::handleInUiContext, onEnd,
                UiAsyncExecutor.DEFAULT_TIMEOUT_SECONDS);
    }

    private <T> void loadInOrder(final LoadOrder order, final Supplier<T> dataLoader, final Consumer<T> onSuccess,
            final Consumer<Throwable> onError, final Runnable onEnd, final int timeoutSeconds) {
        final int load = order.start();
        this.loadDataAsync(dataLoader, result -> {
            onEnd.run();
            if (order.show(load)) {
                onSuccess.accept(result);
            }
        }, throwable -> {
            onEnd.run();
            if (!order.isOvertaken(load)
                    || MidasErrorHandler.unwrapAsyncThrowable(throwable) instanceof AuthenticationException) {
                onError.accept(throwable);
            }
        }, timeoutSeconds);
    }

    /** Returns what a component runs when the session has expired: go to the login. */
    protected Runnable getAuthFailureRunnable() {
        return () -> this.getUI().ifPresent(LoginView::openAfterExpiry);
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
