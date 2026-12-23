package de.vptr.midas.gui.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import com.vaadin.flow.component.PushConfiguration;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.page.Page;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.Location;

import de.vptr.midas.gui.dto.AuthResultDto;
import de.vptr.midas.gui.service.AuthService;
import de.vptr.midas.gui.util.NotificationUtil;
import de.vptr.midas.gui.util.UiTestUtil;

@ExtendWith(MockitoExtension.class)
class LoginViewTest {

    private static final String USERNAME = "member";
    private static final String PASSWORD = "secret";
    private static final String TICKET = "ticket";

    @Mock
    private AuthService authService;

    @Mock
    private Page page;

    @Mock
    private PushConfiguration push;

    @InjectMocks
    private LoginView loginView;

    private MockedStatic<NotificationUtil> notificationMock;

    @BeforeEach
    void setUp() {
        UI.setCurrent(mock(UI.class));
        this.notificationMock = mockStatic(NotificationUtil.class, CALLS_REAL_METHODS);
        this.notificationMock.when(() -> NotificationUtil.showError(anyString())).thenAnswer(invocation -> null);
    }

    @AfterEach
    void tearDown() {
        this.notificationMock.close();
        UI.setCurrent(null);
    }

    @Test
    void handleAuthenticationError_shouldHideRawExceptionText_whenUnexpectedFailureOccurs() throws Exception {
        final var view = new LoginView();
        final var passwordField = new PasswordField();
        passwordField.setValue("secret");
        final var loginButton = new Button("Authenticating...");
        loginButton.setEnabled(false);

        this.invoke(view, "handleAuthenticationError", Throwable.class,
                new RuntimeException("database password leaked"), passwordField, loginButton);

        this.notificationMock.verify(() -> NotificationUtil.showError("Login failed. Please try again."));
        assertThat(passwordField.getValue()).isEmpty();
        assertThat(loginButton.isEnabled()).isTrue();
        assertThat(loginButton.getText()).isEqualTo("Login");
    }

    @Test
    void handleAuthenticationError_shouldShowTimeoutMessage_whenAuthenticationTimesOut() throws Exception {
        final var view = new LoginView();
        final var passwordField = new PasswordField();
        final var loginButton = new Button("Authenticating...");
        loginButton.setEnabled(false);

        this.invoke(view, "handleAuthenticationError", Throwable.class, new TimeoutException("slow backend"),
                passwordField, loginButton);

        this.notificationMock.verify(() -> NotificationUtil.showError("Authentication timed out. Please try again."));
        assertThat(loginButton.isEnabled()).isTrue();
        assertThat(loginButton.getText()).isEqualTo("Login");
    }

    @ParameterizedTest
    @CsvSource({ "login?renamed, 1", "login, 0" })
    void beforeEnter_shouldExplainTheSignOut_onlyAfterRename(final String location, final int messages) {
        final var event = mock(BeforeEnterEvent.class);
        when(event.getLocation()).thenReturn(new Location(location));
        this.notificationMock.when(() -> NotificationUtil.showWarning(anyString())).thenAnswer(invocation -> null);

        this.loginView.beforeEnter(event);

        this.notificationMock.verify(() -> NotificationUtil.showWarning("Username changed. Please sign in again."),
                times(messages));
    }

    @ParameterizedTest
    @CsvSource({ "login?expired, 1", "login, 0" })
    void beforeEnter_shouldExplainTheSignOut_onlyAfterExpiry(final String location, final int messages) {
        final var event = mock(BeforeEnterEvent.class);
        when(event.getLocation()).thenReturn(new Location(location));

        this.loginView.beforeEnter(event);

        this.notificationMock.verify(() -> NotificationUtil.showError("Session expired. Please log in again."),
                times(messages));
    }

    @Test
    void openAfterExpiry_shouldNavigateWithTheParameter() {
        final var ui = UI.getCurrentOrThrow();

        LoginView.openAfterExpiry(ui);

        verify(ui).navigate(LoginView.class, LoginView.EXPIRED);
    }

    @Test
    void click_shouldRenewTheSession_beforeItChecksTheCredentials() {
        when(this.authService.renewSession()).thenReturn(TICKET);

        this.clickLogin();

        // The check runs on another thread, so wait for it before looking at the order.
        verify(this.authService, timeout(5000)).authenticate(USERNAME, PASSWORD, TICKET);
        final var order = inOrder(this.authService);
        order.verify(this.authService).renewSession();
        order.verify(this.authService).authenticate(USERNAME, PASSWORD, TICKET);
        verify(this.page, never()).setLocation(anyString());
    }

    /** Push is off by then, so nothing else would bring the result to the browser. */
    @Test
    void click_shouldPollForTheResult_whileTheCheckRuns() {
        when(this.authService.renewSession()).thenReturn(TICKET);

        this.clickLogin();

        assertThat(UI.getCurrentOrThrow().getPollInterval()).isPositive();
        verifyNoInteractions(this.push);
    }

    @Test
    void click_shouldNotCheckTheCredentials_whenTheRenewalFails() {
        when(this.authService.renewSession()).thenThrow(new IllegalStateException("no request"));

        this.clickLogin();

        this.notificationMock.verify(() -> NotificationUtil.showError("Login failed. Please try again."));
        assertThat(UiTestUtil.findButton(this.loginView, "Login").isEnabled()).isTrue();
        assertThat(UI.getCurrentOrThrow().getPollInterval()).isNegative();
        verifyNoInteractions(this.push);
        this.verifyNoCheck();
    }

    @Test
    void click_shouldOnlyLoadTheStartPage_whenTheSessionIsSignedIn() {
        // Signed in elsewhere after this page was opened.
        when(this.authService.isAuthenticated()).thenReturn(false, true);

        this.clickLogin();

        verify(this.page).setLocation("./");
        verify(this.authService, never()).renewSession();
        this.verifyNoCheck();
    }

    /** Going back during the check takes the view off its page, but the user is signed in all the same. */
    @Test
    void handleAuthenticationResult_shouldLoadTheStartPage_evenIfTheViewIsGone() throws Exception {
        when(UI.getCurrentOrThrow().getPage()).thenReturn(this.page);

        this.invoke(new LoginView(), "handleAuthenticationResult", AuthResultDto.class, AuthResultDto.success(),
                new PasswordField(), new Button());

        verify(this.page).setLocation("./");
    }

    /** A browser that is just reconnecting would lose the message if push came back with it. */
    @Test
    void handleAuthenticationResult_shouldStopPolling_andLeavePushOff_afterFailedCheck() throws Exception {
        this.invoke(new LoginView(), "handleAuthenticationResult", AuthResultDto.class,
                AuthResultDto.invalidCredentials(), new PasswordField(), new Button());

        verify(UI.getCurrentOrThrow()).setPollInterval(-1);
        verify(UI.getCurrentOrThrow(), never()).getPushConfiguration();
    }

    @Test
    void handleAuthenticationResult_shouldLoadTheErrorPage_evenIfTheViewIsGone() throws Exception {
        when(UI.getCurrentOrThrow().getPage()).thenReturn(this.page);

        this.invoke(new LoginView(), "handleAuthenticationResult", AuthResultDto.class,
                AuthResultDto.backendUnavailable(), new PasswordField(), new Button());

        verify(this.page).setLocation("./backend-error");
    }

    /** Waits a little, as a check would run on another thread. */
    private void verifyNoCheck() {
        verify(this.authService, after(200).never()).authenticate(any(), any(), any());
    }

    /** Opens the login page, fills it in and clicks Login. */
    private void clickLogin() {
        final var ui = new UI() {
            @Override
            public Page getPage() {
                return LoginViewTest.this.page;
            }

            @Override
            public PushConfiguration getPushConfiguration() {
                return LoginViewTest.this.push;
            }
        };
        ui.add(this.loginView);
        UI.setCurrent(ui);
        final var event = mock(BeforeEnterEvent.class);
        when(event.getLocation()).thenReturn(new Location("login"));
        this.loginView.beforeEnter(event);

        UiTestUtil.findComponents(this.loginView, TextField.class).get(0).setValue(USERNAME);
        UiTestUtil.findComponents(this.loginView, PasswordField.class).get(0).setValue(PASSWORD);
        UiTestUtil.findButton(this.loginView, "Login").click();
    }

    @SuppressWarnings("PMD.AvoidAccessibilityAlteration")
    private <T> void invoke(final LoginView view, final String handler, final Class<T> type, final T outcome,
            final PasswordField passwordField, final Button loginButton) throws Exception {
        final Method method = LoginView.class.getDeclaredMethod(handler, type, PasswordField.class, Button.class);
        method.setAccessible(true);
        method.invoke(view, outcome, passwordField, loginButton);
    }
}
