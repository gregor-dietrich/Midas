package de.vptr.midas.gui;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.concurrent.CompletionException;

import org.junit.jupiter.api.Test;

import com.vaadin.flow.router.QueryParameters;
import com.vaadin.flow.server.ErrorEvent;

import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.exception.ServiceException;
import de.vptr.midas.gui.view.AbstractUiTestBase;
import de.vptr.midas.gui.view.LoginView;

class SessionErrorHandlerTest extends AbstractUiTestBase {

    @Test
    void error_shouldOpenTheLoginAsExpired_whenTheSessionHasExpired() {
        this.handle(new CompletionException(new AuthenticationException("Session expired")));

        verify(this.ui).navigate(LoginView.class, LoginView.EXPIRED);
    }

    @Test
    void error_shouldStayOnThePage_whenAnythingElseFails() {
        this.handle(new ServiceException("Backend failed"));

        verify(this.ui, never()).navigate(eq(LoginView.class), any(QueryParameters.class));
    }

    private void handle(final Throwable throwable) {
        new SessionErrorHandler().error(new ErrorEvent(throwable));
    }
}
