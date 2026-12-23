package de.vptr.midas.gui.view;

import java.util.concurrent.TimeoutException;

import jakarta.inject.Inject;

import org.jboss.logging.Logger;
import org.vaadin.lineawesome.LineAwesomeIcon;

import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.QueryParameters;
import com.vaadin.flow.router.Route;

import de.vptr.midas.gui.dto.AuthResultDto;
import de.vptr.midas.gui.service.AuthService;
import de.vptr.midas.gui.util.LogSanitizer;
import de.vptr.midas.gui.util.MidasErrorHandler;
import de.vptr.midas.gui.util.NotificationUtil;
import de.vptr.midas.gui.util.UiAsyncExecutor;

/** Login view for user authentication. */
@Route(value = "login", layout = MainLayout.class)
@PageTitle("Midas - Login")
public class LoginView extends VerticalLayout implements BeforeEnterObserver {

    /** Query parameters that show why someone who renamed their own account has to sign in again. */
    public static final QueryParameters RENAMED = QueryParameters.of("renamed", "");

    /** Query parameters that show why someone whose session has expired has to sign in again. */
    public static final QueryParameters EXPIRED = QueryParameters.of("expired", "");

    private static final Logger LOG = Logger.getLogger(LoginView.class);

    private static final String START_PAGE = "./";
    private static final String ERROR_PAGE = "./backend-error";

    /** How often the page asks for the result of a check; {@link AuthService#renewSession()} switches push off. */
    private static final int RESULT_POLL_INTERVAL_MS = 200;

    @Inject
    transient AuthService authService;

    private boolean initialized = false;

    /** Initializes LoginView. */
    public LoginView() {
        this.setSizeFull();
        this.setAlignItems(Alignment.CENTER);
        this.setJustifyContentMode(JustifyContentMode.CENTER);
    }

    /**
     * Opens the login page after the session has expired. The page shows the message, not the caller: ending the
     * session reloads the browser's page, which drops a notification but keeps the address.
     */
    public static void openAfterExpiry(final UI ui) {
        ui.navigate(LoginView.class, EXPIRED);
    }

    @Override
    public void beforeEnter(final BeforeEnterEvent event) {
        if (this.authService.isAuthenticated()) {
            event.forwardTo(HomeView.class);
            return;
        }
        if (!this.initialized) {
            this.buildUi();
            this.initialized = true;
        }
        final var parameters = event.getLocation().getQueryParameters();
        if (parameters.equals(RENAMED)) {
            NotificationUtil.showWarning("Username changed. Please sign in again.");
        }
        if (parameters.equals(EXPIRED)) {
            NotificationUtil.showError("Session expired. Please log in again.");
        }
    }

    private void buildUi() {
        final var title = new H1("Midas - Login");

        final var usernameField = new TextField("Username");
        usernameField.setPrefixComponent(LineAwesomeIcon.USER_SOLID.create());
        usernameField.setRequired(true);
        usernameField.setMaxLength(255);
        usernameField.setWidth("300px");

        final var passwordField = new PasswordField("Password");
        passwordField.setPrefixComponent(LineAwesomeIcon.LOCK_SOLID.create());
        passwordField.setRequired(true);
        passwordField.setMaxLength(255);
        passwordField.setWidth("300px");

        final var loginButton = new Button("Login");
        loginButton.addClickListener(e -> {
            // Nothing typed into a leftover login page may touch a signed-in session, not even its other pages.
            if (this.authService.isAuthenticated()) {
                loadPage(START_PAGE);
                return;
            }

            final var username = usernameField.getValue();
            final var password = passwordField.getValue();

            try {
                // Disable button during authentication
                loginButton.setEnabled(false);
                loginButton.setText("Authenticating...");
                final var ticket = this.authService.renewSession();
                UI.getCurrentOrThrow().setPollInterval(RESULT_POLL_INTERVAL_MS);
                UiAsyncExecutor.execute(() -> this.authService.authenticate(username, password, ticket),
                        result -> this.handleAuthenticationResult(result, passwordField, loginButton),
                        throwable -> this.handleAuthenticationError(throwable, passwordField, loginButton));
            } catch (final RuntimeException ex) {
                this.handleAuthenticationError(ex, passwordField, loginButton);
            }
        });

        loginButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        loginButton.addClickShortcut(Key.ENTER);
        loginButton.setWidth("300px");

        this.add(title, usernameField, passwordField, loginButton);

        usernameField.focus();
    }

    private void handleAuthenticationResult(final AuthResultDto result, final PasswordField passwordField,
            final Button loginButton) {
        try {
            LOG.tracef("Authentication result - Status: %s, Message: %s", LogSanitizer.sanitize(result.getStatus()),
                    LogSanitizer.sanitize(result.getMessage()));

            switch (result.getStatus()) {
                case SUCCESS -> {
                    LOG.trace("Authentication successful, loading the start page");
                    passwordField.clear();
                    loadPage(START_PAGE);
                }
                case INVALID_CREDENTIALS -> {
                    LOG.trace("Invalid credentials, showing error message");
                    NotificationUtil.showError(result.getMessage());
                    passwordField.clear();
                    passwordField.focus();
                }
                case BACKEND_UNAVAILABLE -> {
                    LOG.error("Backend unavailable during login, redirecting to error page");
                    loadPage(ERROR_PAGE);
                }
                case INVALID_INPUT -> {
                    LOG.trace("Invalid input, showing warning");
                    NotificationUtil.showWarning(result.getMessage());
                }
                default -> {
                    LOG.errorf("Unknown authentication result status: %s", LogSanitizer.sanitize(result.getStatus()));
                    NotificationUtil.showError("Unknown error occurred");
                }
            }
        } finally {
            this.resetLoginButton(loginButton);
        }
    }

    /**
     * Loads a new page instead of navigating to a view: this one has push switched off, which other views need. Asks
     * the current page rather than this view's, which has none once the user has gone back during the check.
     */
    private static void loadPage(final String location) {
        UI.getCurrentOrThrow().getPage().setLocation(location);
    }

    private void handleAuthenticationError(final Throwable throwable, final PasswordField passwordField,
            final Button loginButton) {
        try {
            final Throwable cause = MidasErrorHandler.unwrapAsyncThrowable(throwable);
            LOG.error("Exception during authentication", cause);
            if (cause instanceof TimeoutException) {
                NotificationUtil.showError("Authentication timed out. Please try again.");
            } else {
                NotificationUtil.showError(cause, "Login failed. Please try again.");
            }
            passwordField.clear();
            passwordField.focus();
        } finally {
            this.resetLoginButton(loginButton);
        }
    }

    private void resetLoginButton(final Button loginButton) {
        UI.getCurrentOrThrow().setPollInterval(-1);
        loginButton.setEnabled(true);
        loginButton.setText("Login");
    }
}
