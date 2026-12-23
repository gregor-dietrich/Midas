package de.vptr.midas.gui.util;

import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import jakarta.annotation.Nullable;
import jakarta.ws.rs.ProcessingException;

import org.jboss.logging.Logger;

import com.vaadin.flow.component.UI;

import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.view.BackendErrorView;
import de.vptr.midas.gui.view.LoginView;

/** Handler for error events. */
public final class MidasErrorHandler {

    private static final Logger LOG = Logger.getLogger(MidasErrorHandler.class);

    private MidasErrorHandler() {
    }

    /**
     * Centralized async error handler, for use inside an existing ui.access() block. Unwraps CompletionException, then
     * dispatches to auth/service/generic handling.
     */
    public static void handleInUiContext(final Throwable throwable) {
        final Throwable cause = unwrapAsyncThrowable(throwable);
        dispatch(cause, UI.getCurrent());
    }

    /** Unwraps async wrapper exceptions. */
    @Nullable
    public static Throwable unwrapAsyncThrowable(@Nullable final Throwable throwable) {
        if (throwable == null) {
            return null;
        }
        Throwable rootCause = throwable;
        while ((rootCause instanceof CompletionException || rootCause instanceof ExecutionException)
                && rootCause.getCause() != null) {
            rootCause = rootCause.getCause();
        }
        return rootCause;
    }

    /**
     * Logs a failure whose page is gone. The session's error handler cannot do it: it is bound to Vaadin's service
     * scope, which is not active on a background thread.
     */
    public static void handleDetached(final Throwable throwable) {
        final var cause = unwrapAsyncThrowable(throwable);
        switch (cause) {
            case final TimeoutException e -> LOG.warn("Detached async operation timed out", e);
            case final AuthenticationException e -> LOG.warn("Detached async authentication failure", e);
            case final ServiceException e -> LOG.error("Detached async service failure", e);
            case null, default -> LOG.error("Detached async operation failed", cause);
        }
    }

    /** Logs exception details and shows a sanitized notification. */
    public static void showSanitizedError(@Nullable final Throwable throwable, @Nullable final String fallbackMessage) {
        final Throwable cause = unwrapAsyncThrowable(throwable);
        logUserFacing(cause, fallbackMessage);
        NotificationUtil.showError(resolveUserMessage(cause, fallbackMessage));
    }

    private static void dispatch(@Nullable final Throwable cause, final UI ui) {
        if (cause instanceof AuthenticationException) {
            LOG.warn("Authentication error, redirecting to login", cause);
            LoginView.openAfterExpiry(ui);
        } else if (cause instanceof TimeoutException) {
            LOG.warn("Async operation timed out", cause);
            NotificationUtil.showError("Operation timed out. Please try again.");
        } else if (cause instanceof ServiceException && isConnectionFailure(cause)) {
            LOG.error("Backend connection failed, redirecting to error page", cause);
            ui.navigate(BackendErrorView.class);
        } else if (cause instanceof ServiceException) {
            LOG.error("Service error during async operation", cause);
            NotificationUtil.showError("Operation failed. Please try again.");
        } else if (cause != null) {
            LOG.error("Unexpected error during async operation", cause);
            NotificationUtil.showError("An unexpected error occurred");
        } else {
            LOG.error("Unknown error during async operation");
            NotificationUtil.showError("An unexpected error occurred");
        }
    }

    private static boolean isConnectionFailure(@Nullable final Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof ProcessingException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    static String resolveUserMessage(@Nullable final Throwable cause, @Nullable final String fallbackMessage) {
        if (cause instanceof TimeoutException) {
            return "Operation timed out. Please try again.";
        }
        if (fallbackMessage != null && !fallbackMessage.isBlank()) {
            return fallbackMessage;
        }
        if (cause instanceof ServiceException) {
            return "Operation failed. Please try again.";
        }
        return "An unexpected error occurred";
    }

    private static void logUserFacing(@Nullable final Throwable cause, @Nullable final String fallbackMessage) {
        final String message = resolveUserMessage(cause, fallbackMessage);
        if (cause instanceof TimeoutException) {
            LOG.warnf(cause, "Timeout shown to user: %s", LogSanitizer.sanitize(message));
        } else if (cause instanceof ServiceException) {
            LOG.errorf(cause, "Service failure shown to user: %s", LogSanitizer.sanitize(message));
        } else if (cause != null) {
            LOG.errorf(cause, "Unexpected failure shown to user: %s", LogSanitizer.sanitize(message));
        } else {
            LOG.errorf("Unknown failure shown to user: %s", LogSanitizer.sanitize(message));
        }
    }
}
