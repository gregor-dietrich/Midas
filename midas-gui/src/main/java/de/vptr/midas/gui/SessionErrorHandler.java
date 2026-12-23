package de.vptr.midas.gui;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.server.DefaultErrorHandler;
import com.vaadin.flow.server.ErrorEvent;
import com.vaadin.quarkus.annotation.VaadinServiceEnabled;
import com.vaadin.quarkus.annotation.VaadinServiceScoped;

import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.util.MidasErrorHandler;
import de.vptr.midas.gui.view.LoginView;

/**
 * Handles what no view catches, above all a failed request of a lazy grid: an expired session leads to the login page,
 * anything else is only logged, as by Vaadin's own handler.
 */
@VaadinServiceEnabled
@VaadinServiceScoped
public class SessionErrorHandler extends DefaultErrorHandler {

    @Override
    public void error(final ErrorEvent event) {
        final var ui = UI.getCurrent();
        if (ui != null
                && MidasErrorHandler.unwrapAsyncThrowable(event.getThrowable()) instanceof AuthenticationException) {
            LoginView.openAfterExpiry(ui);
            return;
        }
        super.error(event);
    }
}
