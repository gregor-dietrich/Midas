package de.vptr.midas.gui.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

import jakarta.ws.rs.ProcessingException;

import org.junit.jupiter.api.Test;

import com.vaadin.flow.router.QueryParameters;

import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.view.AbstractUiTestBase;
import de.vptr.midas.gui.view.BackendErrorView;
import de.vptr.midas.gui.view.LoginView;

class MidasErrorHandlerTest extends AbstractUiTestBase {

    @Test
    void handleInUiContext_shouldShowError_whenServiceException() {
        final var ex = new ServiceException("Something went wrong");

        MidasErrorHandler.handleInUiContext(ex);

        this.notificationMock.verify(() -> NotificationUtil.showError("Operation failed. Please try again."));
        verify(this.ui, never()).navigate(eq(LoginView.class), any(QueryParameters.class));
        verify(this.ui, never()).navigate(BackendErrorView.class);
    }

    @Test
    void handleInUiContext_shouldNavigateToBackendError_whenServiceExceptionWithConnectionFailure() {
        final var ex = new ServiceException("Backend connection failed", new ProcessingException("Connection refused"));

        MidasErrorHandler.handleInUiContext(ex);

        verify(this.ui).navigate(BackendErrorView.class);
        this.notificationMock.verify(() -> NotificationUtil.showError(any()), never());
    }

    @Test
    void handleInUiContext_shouldShowGenericError_whenUnexpectedException() {
        final var ex = new RuntimeException("unexpected");

        MidasErrorHandler.handleInUiContext(ex);

        this.notificationMock.verify(() -> NotificationUtil.showError("An unexpected error occurred"));
        verify(this.ui, never()).navigate(eq(LoginView.class), any(QueryParameters.class));
    }

    @Test
    void handleInUiContext_shouldShowTimeoutMessage_whenTimeoutException() {
        final var ex = new TimeoutException("slow");

        MidasErrorHandler.handleInUiContext(ex);

        this.notificationMock.verify(() -> NotificationUtil.showError("Operation timed out. Please try again."));
        verify(this.ui, never()).navigate(eq(LoginView.class), any(QueryParameters.class));
    }

    @Test
    void handleInUiContext_shouldUnwrapNestedCompletionException() {
        final var cause = new ServiceException("deep error");
        final var inner = new CompletionException(cause);
        final var outer = new CompletionException(inner);

        MidasErrorHandler.handleInUiContext(outer);

        this.notificationMock.verify(() -> NotificationUtil.showError("Operation failed. Please try again."));
    }

    @Test
    void handleInUiContext_shouldNavigateToLogin_whenAuthenticationException() {
        final var ex = new AuthenticationException("Session expired");

        MidasErrorHandler.handleInUiContext(ex);

        verify(this.ui).navigate(LoginView.class, LoginView.EXPIRED);
        this.notificationMock.verifyNoInteractions();
    }

    @Test
    void handleInUiContext_shouldUnwrapCompletionException() {
        final var cause = new AuthenticationException("expired");
        final var wrapped = new CompletionException(cause);

        MidasErrorHandler.handleInUiContext(wrapped);

        verify(this.ui).navigate(LoginView.class, LoginView.EXPIRED);
    }

    @Test
    void showSanitizedError_shouldUseFallbackMessage_whenUnexpectedExceptionContainsSensitiveText() {
        MidasErrorHandler.showSanitizedError(new RuntimeException("password=secret"),
                "Saving user failed. Please try again.");

        this.notificationMock.verify(() -> NotificationUtil.showError("Saving user failed. Please try again."));
    }

    @Test
    void unwrapAsyncThrowable_shouldUnwrapNestedAsyncWrappers() {
        final var cause = new AuthenticationException("Session expired");
        final var wrapped = new CompletionException(new ExecutionException(cause));

        assertThat(MidasErrorHandler.unwrapAsyncThrowable(wrapped)).isSameAs(cause);
    }
}
