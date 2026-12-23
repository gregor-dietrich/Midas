package de.vptr.midas.gui.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import jakarta.annotation.Nullable;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.assertj.core.api.Assertions;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;

import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.server.VaadinSessionState;

import de.vptr.midas.gui.client.AuthClient;
import de.vptr.midas.gui.dto.AuthResultDto;
import de.vptr.midas.gui.exception.AuthenticationException;
import de.vptr.midas.gui.util.AbstractSessionServiceTestBase;

class AuthServiceTest extends AbstractSessionServiceTestBase {

    private static final String TICKET_ATTRIBUTE = "sign-in.ticket";
    private static final String TICKET = "ticket";

    @Mock
    @RestClient
    AuthClient authClient;

    @Mock
    UserRankService userRankService;

    @Mock
    SessionAuthorizationStore sessionAuthorizationStore;

    @InjectMocks
    AuthService authService;

    @BeforeEach
    void openSession() {
        lenient().when(this.vaadinSession.getState()).thenReturn(VaadinSessionState.OPEN);
    }

    @Test
    void authenticate_shouldReturnSuccess_whenCredentialsAreValid() {
        // Given
        final String username = "testuser";
        final String password = "testpass";
        final String newSessionId = "new-session";
        final String expectedHeader = "Basic "
                + Base64.getEncoder().encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
        when(this.vaadinSession.getAttribute(TICKET_ATTRIBUTE)).thenReturn(TICKET);
        when(this.sessionAuthorizationStore.createSession(expectedHeader)).thenReturn(newSessionId);

        // When
        final AuthResultDto result = this.authService.authenticate(username, password, TICKET);

        // Then
        assertThat(result.getStatus()).isEqualTo(AuthResultDto.Status.SUCCESS);
        verify(this.sessionAuthorizationStore).createSession(expectedHeader);
        verify(this.vaadinSession).setAttribute("authenticated.username", username);
        verify(this.vaadinSession).setAttribute("authenticated.session-id", newSessionId);
        verify(this.vaadinSession).setAttribute("authenticated.status", true);
        verify(this.vaadinSession).setAttribute(TICKET_ATTRIBUTE, null);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "ticket of a later click")
    void authenticate_shouldSignNobodyIn_whenItsTicketIsNotTheStoredOne(@Nullable final String storedTicket) {
        when(this.vaadinSession.getAttribute(TICKET_ATTRIBUTE)).thenReturn(storedTicket);

        this.assertRefused(this.authService.authenticate("testuser", "testpass", TICKET));
    }

    @Test
    @SuppressWarnings("NullAway")
    void authenticate_shouldSignNobodyIn_whenThereIsNoTicketAtAll() {
        this.assertRefused(this.authService.authenticate("testuser", "testpass", null));
    }

    private void assertRefused(final AuthResultDto result) {
        verify(this.authClient).validateCredentials(anyString());
        assertThat(result.getStatus()).isEqualTo(AuthResultDto.Status.INVALID_CREDENTIALS);
        verifyNoInteractions(this.sessionAuthorizationStore, this.userRankService);
        this.verifySessionUntouched();
    }

    private void verifySessionUntouched() {
        verify(this.vaadinSession, never()).setAttribute(anyString(), any());
        verify(this.vaadinSession, never()).close();
    }

    /** The API stores usernames in lower case, and the views compare the session's name with those. */
    @Test
    void authenticate_shouldKeepUsernameInLowerCase() {
        when(this.vaadinSession.getAttribute(TICKET_ATTRIBUTE)).thenReturn(TICKET);
        when(this.sessionAuthorizationStore.createSession(anyString())).thenReturn("new-session");

        assertThat(this.authService.authenticate("TestUser", "testpass", TICKET).getStatus())
                .isEqualTo(AuthResultDto.Status.SUCCESS);

        verify(this.vaadinSession).setAttribute("authenticated.username", "testuser");
    }

    /** Basic Auth would sign in the part before the colon, and the session would keep a name no account has. */
    @Test
    void authenticate_shouldRefuseNameWithColon_withoutCallingTheApi() {
        assertThat(this.authService.authenticate("alice:pass", "wo:rd", TICKET).getStatus())
                .isEqualTo(AuthResultDto.Status.INVALID_CREDENTIALS);

        verifyNoInteractions(this.authClient);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null",
            value = { "alice, alice, true", "alice, bob, false", "null, alice, false", "null, null, false" })
    void isCurrentUser_shouldMatchOnlyTheSessionsName(@Nullable final String sessionName,
            @Nullable final String username, final boolean expected) {
        when(this.vaadinSession.getAttribute("authenticated.username")).thenReturn(sessionName);

        assertThat(this.authService.isCurrentUser(username)).isEqualTo(expected);
    }

    @Test
    void authenticate_shouldReturnInvalidInput_whenUsernameIsEmpty() {
        // When
        final AuthResultDto result = this.authService.authenticate("", "password", TICKET);

        // Then
        assertThat(result.getStatus()).isEqualTo(AuthResultDto.Status.INVALID_INPUT);
    }

    @Test
    void authenticate_shouldReturnInvalidInput_whenPasswordIsEmpty() {
        // When
        final AuthResultDto result = this.authService.authenticate("username", "", TICKET);

        // Then
        assertThat(result.getStatus()).isEqualTo(AuthResultDto.Status.INVALID_INPUT);
    }

    @Test
    @SuppressWarnings("NullAway")
    void authenticate_shouldReturnInvalidInput_whenUsernameIsNull() {
        // When
        final AuthResultDto result = this.authService.authenticate(null, "password", TICKET);

        // Then
        assertThat(result.getStatus()).isEqualTo(AuthResultDto.Status.INVALID_INPUT);
    }

    @Test
    @SuppressWarnings("NullAway")
    void authenticate_shouldReturnInvalidInput_whenPasswordIsNull() {
        // When
        final AuthResultDto result = this.authService.authenticate("username", null, TICKET);

        // Then
        assertThat(result.getStatus()).isEqualTo(AuthResultDto.Status.INVALID_INPUT);
    }

    @Test
    void authenticate_shouldReturnInvalidCredentials_when401Received() {
        // Given
        final String username = "testuser";
        final String password = "wrongpass";

        final Response response = Mockito.mock(Response.class);
        final Response.StatusType statusType = Mockito.mock(Response.StatusType.class);

        when(response.getStatus()).thenReturn(401);
        when(response.getStatusInfo()).thenReturn(statusType);
        when(statusType.getStatusCode()).thenReturn(401);

        final WebApplicationException exception = new WebApplicationException(response);
        doThrow(exception).when(this.authClient).validateCredentials(anyString());

        // When
        final AuthResultDto result = this.authService.authenticate(username, password, TICKET);

        // Then
        assertThat(result.getStatus()).isEqualTo(AuthResultDto.Status.INVALID_CREDENTIALS);
        this.verifySessionUntouched();
    }

    @Test
    void authenticate_shouldReturnBackendUnavailable_whenProcessingExceptionWithConnectException() {
        this.assertBackendUnavailable(
                new ProcessingException("Connection failed", new ConnectException("Connection refused")));
    }

    @Test
    void authenticate_shouldReturnBackendUnavailable_whenProcessingException() {
        this.assertBackendUnavailable(new ProcessingException("Network error"));
    }

    private void assertBackendUnavailable(final RuntimeException exception) {
        doThrow(exception).when(this.authClient).validateCredentials(anyString());
        final AuthResultDto result = this.authService.authenticate("testuser", "testpass", TICKET);
        assertThat(result.getStatus()).isEqualTo(AuthResultDto.Status.BACKEND_UNAVAILABLE);
        assertThat(result.getMessage()).isEqualTo("Backend service unavailable. Please try again later.");
        this.verifySessionUntouched();
    }

    @Test
    void authenticate_shouldReturnBackendUnavailable_whenSessionUnavailableAfterValidation() {
        this.vaadinSessionMock.when(VaadinSession::getCurrent).thenReturn(null);

        final AuthResultDto result = this.authService.authenticate("testuser", "testpass", TICKET);

        assertThat(result.getStatus()).isEqualTo(AuthResultDto.Status.BACKEND_UNAVAILABLE);
        assertThat(result.getMessage()).isEqualTo("Backend service unavailable. Please try again later.");
        verify(this.sessionAuthorizationStore, never()).createSession(anyString());
    }

    @Test
    void authenticate_shouldReturnBackendUnavailable_whenUnexpectedRuntimeExceptionOccurs() {
        this.assertBackendUnavailable(new IllegalStateException("secret backend detail"));
    }

    @Test
    void authenticate_shouldSignNobodyIn_whenTheSessionHasEnded() {
        lenient().when(this.vaadinSession.getAttribute(TICKET_ATTRIBUTE)).thenReturn(TICKET);
        when(this.vaadinSession.getState()).thenReturn(VaadinSessionState.CLOSING);

        assertThat(this.authService.authenticate("testuser", "testpass", TICKET).getStatus())
                .isEqualTo(AuthResultDto.Status.INVALID_CREDENTIALS);

        verifyNoInteractions(this.sessionAuthorizationStore);
        this.verifySessionUntouched();
    }

    @Test
    void logout_shouldCloseSession() {
        // Given
        when(this.vaadinSession.getAttribute("authenticated.session-id")).thenReturn("session-1");

        // When
        this.authService.logout();

        // Then - the cached rank is cleared under the session lock, and the session is closed
        final var order = inOrder(this.vaadinSession, this.userRankService);
        order.verify(this.vaadinSession).lock();
        order.verify(this.userRankService).clearCachedUserRank();
        order.verify(this.vaadinSession).unlock();
        verify(this.sessionAuthorizationStore).revokeSession("session-1");
        verify(this.vaadinSession).setAttribute("authenticated.username", null);
        verify(this.vaadinSession).setAttribute("authenticated.session-id", null);
        verify(this.vaadinSession).setAttribute("authenticated.status", false);
        verify(this.vaadinSession).close();
    }

    @Test
    void isAuthenticated_shouldReturnTrue_whenSessionHasAuthenticatedStatus() {
        // Given
        when(this.vaadinSession.getAttribute("authenticated.status")).thenReturn(true);
        when(this.vaadinSession.getAttribute("authenticated.session-id")).thenReturn("session-1");
        when(this.sessionAuthorizationStore.resolveAuthorization("session-1")).thenReturn("Basic abc");

        // When
        final boolean result = this.authService.isAuthenticated();

        // Then
        assertThat(result).isTrue();
    }

    @Test
    void isAuthenticated_shouldReturnFalse_whenSessionHasNoAuthenticatedStatus() {
        // Given
        when(this.vaadinSession.getAttribute("authenticated.status")).thenReturn(null);

        // When
        final boolean result = this.authService.isAuthenticated();

        // Then
        assertThat(result).isFalse();
    }

    @Test
    void isAuthenticated_shouldReturnFalseAndClearState_whenAuthorizationMappingIsMissing() {
        // Given
        when(this.vaadinSession.getAttribute("authenticated.status")).thenReturn(true);
        when(this.vaadinSession.getAttribute("authenticated.session-id")).thenReturn("session-1");
        when(this.sessionAuthorizationStore.resolveAuthorization("session-1")).thenReturn(null);

        // When
        final boolean result = this.authService.isAuthenticated();

        // Then
        assertThat(result).isFalse();
        verify(this.vaadinSession).setAttribute("authenticated.username", null);
        verify(this.vaadinSession).setAttribute("authenticated.session-id", null);
        verify(this.vaadinSession).setAttribute("authenticated.status", false);
    }

    @Test
    void isAuthenticated_shouldReturnFalseAndClearState_whenSessionIdIsMissing() {
        when(this.vaadinSession.getAttribute("authenticated.status")).thenReturn(true);
        when(this.vaadinSession.getAttribute("authenticated.session-id")).thenReturn(null);

        final boolean result = this.authService.isAuthenticated();

        assertThat(result).isFalse();
        verify(this.sessionAuthorizationStore, never()).resolveAuthorization(anyString());
        verify(this.vaadinSession).setAttribute("authenticated.username", null);
        verify(this.vaadinSession).setAttribute("authenticated.session-id", null);
        verify(this.vaadinSession).setAttribute("authenticated.status", false);
    }

    @Test
    void isAuthenticated_shouldReturnFalse_whenSessionHasAuthenticatedStatusFalse() {
        // Given
        when(this.vaadinSession.getAttribute("authenticated.status")).thenReturn(false);

        // When
        final boolean result = this.authService.isAuthenticated();

        // Then
        assertThat(result).isFalse();
    }

    @Test
    void getAuthorizationHeader_shouldReturnNull_whenNotAuthenticated() {
        // Given
        when(this.vaadinSession.getAttribute("authenticated.status")).thenReturn(false);

        // When
        final String result = this.authService.getAuthorizationHeader();

        // Then
        assertThat(result).isNull();
    }

    @Test
    void getAuthorizationHeader_shouldReturnNull_whenHeaderIsMissing() {
        // Given
        when(this.vaadinSession.getAttribute("authenticated.status")).thenReturn(true);
        when(this.vaadinSession.getAttribute("authenticated.session-id")).thenReturn("session-1");
        when(this.sessionAuthorizationStore.resolveAuthorization("session-1")).thenReturn(null);

        // When
        final String result = this.authService.getAuthorizationHeader();

        // Then
        assertThat(result).isNull();
    }

    @Test
    void getAuthorizationHeader_shouldReturnStoredHeader_whenAuthenticated() {
        // Given
        final String expectedHeader = "Basic dGVzdHVzZXI6dGVzdHBhc3M=";
        when(this.vaadinSession.getAttribute("authenticated.status")).thenReturn(true);
        when(this.vaadinSession.getAttribute("authenticated.session-id")).thenReturn("session-1");
        when(this.sessionAuthorizationStore.resolveAuthorization("session-1")).thenReturn(expectedHeader);

        // When
        final String result = this.authService.getAuthorizationHeader();

        // Then
        assertThat(result).isNotNull();
        assertThat(result).isEqualTo(expectedHeader);
    }

    @Test
    void requireAuthorizationHeader_shouldReturnStoredHeader_whenAuthenticated() {
        final String expectedHeader = "Basic dGVzdHVzZXI6dGVzdHBhc3M=";
        when(this.vaadinSession.getAttribute("authenticated.status")).thenReturn(true);
        when(this.vaadinSession.getAttribute("authenticated.session-id")).thenReturn("session-1");
        when(this.sessionAuthorizationStore.resolveAuthorization("session-1")).thenReturn(expectedHeader);

        final String result = this.authService.requireAuthorizationHeader();

        assertThat(result).isEqualTo(expectedHeader);
    }

    @Test
    void requireAuthorizationHeader_shouldThrowAuthenticationException_whenAuthorizationMissing() {
        when(this.vaadinSession.getAttribute("authenticated.status")).thenReturn(false);

        Assertions.assertThatThrownBy(() -> this.authService.requireAuthorizationHeader())
                .isInstanceOf(AuthenticationException.class).hasMessage("Authentication required");
    }

    @Test
    void getUsername_shouldReturnStoredUsername() {
        // Given
        final String expectedUsername = "testuser";
        when(this.vaadinSession.getAttribute("authenticated.username")).thenReturn(expectedUsername);

        // When
        final String result = this.authService.getUsername();

        // Then
        assertThat(result).isEqualTo(expectedUsername);
    }

    @Test
    void getUsername_shouldReturnNull_whenStoredUsernameTypeIsUnexpected() {
        // Given
        when(this.vaadinSession.getAttribute("authenticated.username")).thenReturn(true);

        // When
        final String result = this.authService.getUsername();

        // Then
        assertThat(result).isNull();
        verify(this.vaadinSession).setAttribute("authenticated.username", null);
    }
}
